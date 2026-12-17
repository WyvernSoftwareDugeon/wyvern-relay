// Package firelink is the live connection between devices and The Keep.
//
// Each device opens one WebSocket at GET /v1/live (signed in). Over it the
// device tunes to a frequency, asks for and releases the floor, and sends
// audio while it holds the floor. The Keep pushes frequency lists, channel
// state (who is tuned in, who is talking) and other people's audio.
//
// Protocol (text frames are JSON objects with a "type"):
//
//	device -> keep  {"type":"tune","frequency":"alpha"}   tune in (also joins)
//	                {"type":"untune"}
//	                {"type":"floor_request"} / {"type":"floor_release"}
//	                binary frame: audio, 16 kHz mono signed 16-bit little-endian PCM
//	keep -> device  {"type":"hello","user":{...}}
//	                {"type":"frequencies","frequencies":[...]}
//	                {"type":"state","frequency":"alpha","listeners":[...],"talker":{...}|null}
//	                {"type":"floor_granted","maxSeconds":60}
//	                {"type":"floor_denied","talker":{...}}
//	                {"type":"floor_revoked","reason":"time limit"}
//	                {"type":"error","message":"..."}
//	                binary frame: audio from the current talker
package firelink

import (
	"context"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"sort"
	"sync"
	"time"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/auth"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/dragonsbreath"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/frequencies"
	"github.com/coder/websocket"
)

const (
	// sendQueue is how many outgoing frames may wait per device. Audio is
	// dropped when the queue is full; a full queue for other messages
	// disconnects the device as too slow.
	sendQueue = 128
	// maxFrame caps incoming frames: 64 KiB is over a second of audio.
	maxFrame     = 64 << 10
	writeTimeout = 5 * time.Second
	expiryCheck  = 250 * time.Millisecond
)

type outFrame struct {
	binary bool
	data   []byte
}

type conn struct {
	user  auth.User
	tuned string // frequency ID, or "" when not tuned
	send  chan outFrame
	done  chan struct{} // closed when the connection must end
	once  sync.Once
}

func (c *conn) close() { c.once.Do(func() { close(c.done) }) }

// Hub holds every live connection. It is safe for concurrent use.
type Hub struct {
	freqs *frequencies.Store
	floor *dragonsbreath.Floor

	mu    sync.Mutex
	conns map[*conn]struct{}
}

// NewHub returns a hub using the given stores.
func NewHub(freqs *frequencies.Store, floor *dragonsbreath.Floor) *Hub {
	return &Hub{freqs: freqs, floor: floor, conns: make(map[*conn]struct{})}
}

// Run ends talkers whose time is up until ctx is cancelled.
func (h *Hub) Run(ctx context.Context) {
	t := time.NewTicker(expiryCheck)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			h.expireTalkers()
		}
	}
}

// ServeHTTP upgrades a signed-in request to a live connection. It must sit
// behind auth.Store.Require.
func (h *Hub) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	u, ok := auth.UserFrom(r.Context())
	if !ok {
		http.Error(w, "sign in required", http.StatusUnauthorized)
		return
	}
	ws, err := websocket.Accept(w, r, nil)
	if err != nil {
		return // Accept has already written the error response.
	}
	ws.SetReadLimit(maxFrame)
	c := &conn{user: u, send: make(chan outFrame, sendQueue), done: make(chan struct{})}

	h.mu.Lock()
	h.conns[c] = struct{}{}
	h.mu.Unlock()

	ctx, cancel := context.WithCancel(r.Context())
	defer cancel()
	go h.writeLoop(ctx, ws, c)

	h.sendJSON(c, map[string]any{"type": "hello", "user": u})
	h.sendJSON(c, h.frequenciesMsg(u.ID))

	h.readLoop(ctx, ws, c)

	h.disconnect(c)
	ws.Close(websocket.StatusNormalClosure, "")
}

// FrequenciesChanged pushes fresh frequency lists to every device. Call it
// after joins or leaves made outside the live connection.
func (h *Hub) FrequenciesChanged() {
	h.mu.Lock()
	defer h.mu.Unlock()
	h.broadcastFrequenciesLocked()
}

// Left handles a user leaving a frequency through the REST API: their
// devices tuned to it are untuned.
func (h *Hub) Left(freq, userID string) {
	h.mu.Lock()
	defer h.mu.Unlock()
	for c := range h.conns {
		if c.user.ID == userID && c.tuned == freq {
			c.tuned = ""
			h.sendStateTo(c, "")
		}
	}
	h.floor.Release(freq, userID)
	h.broadcastStateLocked(freq)
	h.broadcastFrequenciesLocked()
}

func (h *Hub) readLoop(ctx context.Context, ws *websocket.Conn, c *conn) {
	for {
		typ, data, err := ws.Read(ctx)
		if err != nil {
			return
		}
		select {
		case <-c.done:
			return
		default:
		}
		if typ == websocket.MessageBinary {
			h.relayAudio(c, data)
			continue
		}
		var msg struct {
			Type      string `json:"type"`
			Frequency string `json:"frequency"`
		}
		if err := json.Unmarshal(data, &msg); err != nil {
			h.sendError(c, "invalid JSON")
			continue
		}
		switch msg.Type {
		case "tune":
			h.tune(c, msg.Frequency)
		case "untune":
			h.tune(c, "")
		case "floor_request":
			h.requestFloor(c)
		case "floor_release":
			h.releaseFloor(c)
		default:
			h.sendError(c, "unknown message type")
		}
	}
}

func (h *Hub) writeLoop(ctx context.Context, ws *websocket.Conn, c *conn) {
	for {
		select {
		case <-ctx.Done():
			return
		case <-c.done:
			ws.Close(websocket.StatusPolicyViolation, "too slow")
			return
		case f := <-c.send:
			typ := websocket.MessageText
			if f.binary {
				typ = websocket.MessageBinary
			}
			wctx, cancel := context.WithTimeout(ctx, writeTimeout)
			err := ws.Write(wctx, typ, f.data)
			cancel()
			if err != nil {
				c.close()
				return
			}
		}
	}
}

func (h *Hub) tune(c *conn, freq string) {
	if freq != "" {
		if _, err := h.freqs.Join(freq, c.user.ID); errors.Is(err, frequencies.ErrNotFound) {
			h.sendError(c, "frequency not found")
			return
		}
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	old := c.tuned
	if old == freq {
		h.sendStateTo(c, freq)
		return
	}
	c.tuned = freq
	if old != "" {
		h.releaseIfNoOtherDeviceLocked(old, c)
		h.broadcastStateLocked(old)
	}
	if freq != "" {
		h.broadcastStateLocked(freq)
	} else {
		h.sendStateTo(c, "")
	}
	h.broadcastFrequenciesLocked()
}

func (h *Hub) requestFloor(c *conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if c.tuned == "" {
		h.sendErrorLocked(c, "tune to a frequency first")
		return
	}
	granted, holderID := h.floor.Request(c.tuned, c.user.ID)
	if !granted {
		h.sendJSONLocked(c, map[string]any{"type": "floor_denied", "talker": h.userLocked(holderID)})
		return
	}
	h.sendJSONLocked(c, map[string]any{
		"type":       "floor_granted",
		"maxSeconds": int(h.floor.Remaining(c.tuned).Round(time.Second).Seconds()),
	})
	h.broadcastStateLocked(c.tuned)
}

func (h *Hub) releaseFloor(c *conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if c.tuned != "" && h.floor.Release(c.tuned, c.user.ID) {
		h.broadcastStateLocked(c.tuned)
	}
}

func (h *Hub) relayAudio(c *conn, data []byte) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if c.tuned == "" || !h.floor.IsTalking(c.tuned, c.user.ID) {
		return // Not holding the floor: drop silently.
	}
	frame := outFrame{binary: true, data: data}
	for other := range h.conns {
		if other != c && other.tuned == c.tuned {
			select {
			case other.send <- frame:
			default: // Listener is behind: drop this frame rather than stall everyone.
			}
		}
	}
}

func (h *Hub) expireTalkers() {
	expired := h.floor.Expire()
	if len(expired) == 0 {
		return
	}
	h.mu.Lock()
	defer h.mu.Unlock()
	for _, e := range expired {
		for c := range h.conns {
			if c.user.ID == e.UserID && c.tuned == e.Frequency {
				h.sendJSONLocked(c, map[string]any{"type": "floor_revoked", "reason": "time limit"})
			}
		}
		h.broadcastStateLocked(e.Frequency)
	}
}

func (h *Hub) disconnect(c *conn) {
	c.close()
	h.mu.Lock()
	defer h.mu.Unlock()
	delete(h.conns, c)
	if c.tuned != "" {
		h.releaseIfNoOtherDeviceLocked(c.tuned, c)
		h.broadcastStateLocked(c.tuned)
	}
}

// releaseIfNoOtherDeviceLocked frees the floor c's user holds on freq unless
// another of their devices is still tuned there.
func (h *Hub) releaseIfNoOtherDeviceLocked(freq string, c *conn) {
	for other := range h.conns {
		if other != c && other.user.ID == c.user.ID && other.tuned == freq {
			return
		}
	}
	h.floor.Release(freq, c.user.ID)
}

// ---- messages ----

func (h *Hub) frequenciesMsg(userID string) map[string]any {
	return map[string]any{"type": "frequencies", "frequencies": h.freqs.List(userID)}
}

func (h *Hub) broadcastFrequenciesLocked() {
	for c := range h.conns {
		h.sendJSONLocked(c, h.frequenciesMsg(c.user.ID))
	}
}

// stateMsgLocked describes a frequency: who is tuned in and who is talking.
func (h *Hub) stateMsgLocked(freq string) map[string]any {
	msg := map[string]any{"type": "state", "frequency": freq, "listeners": []auth.User{}, "talker": nil}
	if freq == "" {
		return msg
	}
	seen := map[string]bool{}
	listeners := []auth.User{}
	for c := range h.conns {
		if c.tuned == freq && !seen[c.user.ID] {
			seen[c.user.ID] = true
			listeners = append(listeners, c.user)
		}
	}
	sort.Slice(listeners, func(i, j int) bool {
		if listeners[i].DisplayName != listeners[j].DisplayName {
			return listeners[i].DisplayName < listeners[j].DisplayName
		}
		return listeners[i].ID < listeners[j].ID
	})
	msg["listeners"] = listeners
	if id, ok := h.floor.Holder(freq); ok && h.floor.IsTalking(freq, id) {
		msg["talker"] = h.userLocked(id)
	}
	return msg
}

func (h *Hub) broadcastStateLocked(freq string) {
	msg := h.stateMsgLocked(freq)
	for c := range h.conns {
		if c.tuned == freq {
			h.sendJSONLocked(c, msg)
		}
	}
}

func (h *Hub) sendStateTo(c *conn, freq string) {
	h.sendJSONLocked(c, h.stateMsgLocked(freq))
}

// userLocked finds a connected user's details by ID.
func (h *Hub) userLocked(id string) auth.User {
	for c := range h.conns {
		if c.user.ID == id {
			return c.user
		}
	}
	return auth.User{ID: id}
}

func (h *Hub) sendJSON(c *conn, v any) {
	h.mu.Lock()
	defer h.mu.Unlock()
	h.sendJSONLocked(c, v)
}

func (h *Hub) sendError(c *conn, msg string) {
	h.mu.Lock()
	defer h.mu.Unlock()
	h.sendErrorLocked(c, msg)
}

func (h *Hub) sendErrorLocked(c *conn, msg string) {
	h.sendJSONLocked(c, map[string]any{"type": "error", "message": msg})
}

// sendJSONLocked queues a text frame. A device whose queue is full is
// disconnected, since it would otherwise miss state changes.
func (h *Hub) sendJSONLocked(c *conn, v any) {
	data, err := json.Marshal(v)
	if err != nil {
		log.Printf("firelink: marshal: %v", err)
		return
	}
	select {
	case c.send <- outFrame{data: data}:
	default:
		c.close()
	}
}
