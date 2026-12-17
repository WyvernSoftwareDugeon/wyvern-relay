package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/auth"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/dragonsbreath"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/firelink"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/frequencies"
	"github.com/coder/websocket"
)

// liveServer starts a real HTTP server with the full API and a talk limit.
func liveServer(t *testing.T, maxTalk time.Duration) *httptest.Server {
	t.Helper()
	freqs := frequencies.NewStore(frequencies.Defaults())
	hub := firelink.NewHub(freqs, dragonsbreath.NewFloor(maxTalk))
	ctx, cancel := context.WithCancel(context.Background())
	go hub.Run(ctx)
	srv := httptest.NewServer(newMux(auth.NewStore(), freqs, hub))
	t.Cleanup(func() { srv.Close(); cancel() })
	return srv
}

type frame struct {
	typ  websocket.MessageType
	data []byte
}

// liveClient reads in a background goroutine, because cancelling a Read
// context closes a coder/websocket connection.
type liveClient struct {
	t      *testing.T
	ws     *websocket.Conn
	user   auth.User
	tok    string
	frames chan frame
}

type msg struct {
	Type        string             `json:"type"`
	Frequency   string             `json:"frequency"`
	Listeners   []auth.User        `json:"listeners"`
	Talker      *auth.User         `json:"talker"`
	Frequencies []frequencies.View `json:"frequencies"`
	Reason      string             `json:"reason"`
	Message     string             `json:"message"`
	MaxSeconds  int                `json:"maxSeconds"`
	User        auth.User          `json:"user"`
}

func connect(t *testing.T, srv *httptest.Server, name string) *liveClient {
	t.Helper()
	resp, err := http.Post(srv.URL+"/v1/session", "application/json", strings.NewReader(`{"displayName":"`+name+`"}`))
	if err != nil {
		t.Fatal(err)
	}
	var s struct {
		Token string
		User  auth.User
	}
	json.NewDecoder(resp.Body).Decode(&s)
	resp.Body.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	ws, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(srv.URL, "http")+"/v1/live", &websocket.DialOptions{
		HTTPHeader: http.Header{"Authorization": {"Bearer " + s.Token}},
	})
	if err != nil {
		t.Fatalf("dial: %v", err)
	}
	t.Cleanup(func() { ws.CloseNow() })
	c := &liveClient{t: t, ws: ws, user: s.User, tok: s.Token, frames: make(chan frame, 256)}
	go func() {
		defer close(c.frames)
		for {
			typ, data, err := ws.Read(context.Background())
			if err != nil {
				return
			}
			c.frames <- frame{typ, data}
		}
	}()
	if m := c.expect("hello"); m.User != s.User {
		t.Fatalf("hello user = %+v", m.User)
	}
	c.expect("frequencies")
	return c
}

func (c *liveClient) send(v string) {
	c.t.Helper()
	if err := c.ws.Write(context.Background(), websocket.MessageText, []byte(v)); err != nil {
		c.t.Fatal(err)
	}
}

// next returns the next frame, or an error after a short timeout.
func (c *liveClient) next() (websocket.MessageType, []byte, error) {
	return c.nextWithin(2 * time.Second)
}

func (c *liveClient) nextWithin(d time.Duration) (websocket.MessageType, []byte, error) {
	select {
	case f, ok := <-c.frames:
		if !ok {
			return 0, nil, errors.New("connection closed")
		}
		return f.typ, f.data, nil
	case <-time.After(d):
		return 0, nil, errors.New("timed out")
	}
}

// expect skips frames until a text message of the given type arrives.
func (c *liveClient) expect(typ string) msg {
	c.t.Helper()
	for {
		mt, data, err := c.next()
		if err != nil {
			c.t.Fatalf("%s waiting for %q: %v", c.user.DisplayName, typ, err)
		}
		if mt != websocket.MessageText {
			continue
		}
		var m msg
		json.Unmarshal(data, &m)
		if m.Type == typ {
			return m
		}
	}
}

// expectState waits for a state message that satisfies ok.
func (c *liveClient) expectState(ok func(msg) bool) msg {
	c.t.Helper()
	for {
		m := c.expect("state")
		if ok(m) {
			return m
		}
	}
}

// expectAudio waits for a binary frame.
func (c *liveClient) expectAudio() []byte {
	c.t.Helper()
	for {
		mt, data, err := c.next()
		if err != nil {
			c.t.Fatalf("%s waiting for audio: %v", c.user.DisplayName, err)
		}
		if mt == websocket.MessageBinary {
			return data
		}
	}
}

// expectNoAudio asserts that no binary frame arrives within a short window.
func (c *liveClient) expectNoAudio() {
	c.t.Helper()
	deadline := time.Now().Add(300 * time.Millisecond)
	for {
		mt, _, err := c.nextWithin(time.Until(deadline))
		if err != nil {
			return // timed out: good
		}
		if mt == websocket.MessageBinary {
			c.t.Fatalf("%s got audio it should not have", c.user.DisplayName)
		}
	}
}

func listenerNames(m msg) string {
	var names []string
	for _, u := range m.Listeners {
		names = append(names, u.DisplayName)
	}
	return strings.Join(names, ",")
}

func TestLiveTuneShowsListenersAndCounts(t *testing.T) {
	srv := liveServer(t, time.Minute)
	alice := connect(t, srv, "Alice")
	bob := connect(t, srv, "Bob")

	alice.send(`{"type":"tune","frequency":"alpha"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice" })

	// Bob's frequency list updates live: Alpha now has a member.
	for {
		m := bob.expect("frequencies")
		if m.Frequencies[0].ID == "alpha" && m.Frequencies[0].Members == 1 {
			break
		}
	}

	bob.send(`{"type":"tune","frequency":"alpha"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice,Bob" })

	// Bob moves to Bravo: Alice sees him leave Alpha's listeners.
	bob.send(`{"type":"tune","frequency":"bravo"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice" })
}

func TestLiveUnknownFrequencyAndMessages(t *testing.T) {
	srv := liveServer(t, time.Minute)
	a := connect(t, srv, "A")
	a.send(`{"type":"tune","frequency":"nope"}`)
	if m := a.expect("error"); m.Message != "frequency not found" {
		t.Fatalf("error = %q", m.Message)
	}
	a.send(`{"type":"floor_request"}`)
	if m := a.expect("error"); !strings.Contains(m.Message, "tune") {
		t.Fatalf("error = %q", m.Message)
	}
	a.send(`not json`)
	a.expect("error")
	a.send(`{"type":"dance"}`)
	a.expect("error")
}

func TestLiveFloorAndAudio(t *testing.T) {
	srv := liveServer(t, time.Minute)
	alice := connect(t, srv, "Alice")
	bob := connect(t, srv, "Bob")
	carol := connect(t, srv, "Carol") // on another frequency

	alice.send(`{"type":"tune","frequency":"alpha"}`)
	bob.send(`{"type":"tune","frequency":"alpha"}`)
	carol.send(`{"type":"tune","frequency":"bravo"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice,Bob" })
	bob.expectState(func(m msg) bool { return listenerNames(m) == "Alice,Bob" })

	// Audio before holding the floor is dropped.
	alice.ws.Write(context.Background(), websocket.MessageBinary, []byte{1, 2, 3, 4})
	bob.expectNoAudio()

	alice.send(`{"type":"floor_request"}`)
	if m := alice.expect("floor_granted"); m.MaxSeconds != 60 {
		t.Fatalf("maxSeconds = %d", m.MaxSeconds)
	}
	bob.expectState(func(m msg) bool { return m.Talker != nil && m.Talker.DisplayName == "Alice" })

	// Bob is denied while Alice talks, and told who has the floor.
	bob.send(`{"type":"floor_request"}`)
	if m := bob.expect("floor_denied"); m.Talker == nil || m.Talker.DisplayName != "Alice" {
		t.Fatalf("denied = %+v", m)
	}

	frame := bytes.Repeat([]byte{0x10, 0x20}, 320) // 20 ms of 16 kHz audio
	alice.ws.Write(context.Background(), websocket.MessageBinary, frame)
	if got := bob.expectAudio(); !bytes.Equal(got, frame) {
		t.Fatalf("bob got %d bytes, want the same %d", len(got), len(frame))
	}
	alice.expectNoAudio() // talker does not hear themselves
	carol.expectNoAudio() // other frequency hears nothing

	// Bob's audio is ignored while Alice holds the floor.
	bob.ws.Write(context.Background(), websocket.MessageBinary, frame)
	alice.expectNoAudio()

	alice.send(`{"type":"floor_release"}`)
	bob.expectState(func(m msg) bool { return m.Talker == nil })

	bob.send(`{"type":"floor_request"}`)
	bob.expect("floor_granted")
	bob.ws.Write(context.Background(), websocket.MessageBinary, frame)
	alice.expectAudio()
}

func TestLiveFloorReleasedOnDisconnect(t *testing.T) {
	srv := liveServer(t, time.Minute)
	alice := connect(t, srv, "Alice")
	bob := connect(t, srv, "Bob")
	alice.send(`{"type":"tune","frequency":"alpha"}`)
	bob.send(`{"type":"tune","frequency":"alpha"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice,Bob" })
	alice.send(`{"type":"floor_request"}`)
	alice.expect("floor_granted")
	bob.expectState(func(m msg) bool { return m.Talker != nil })

	alice.ws.Close(websocket.StatusNormalClosure, "bye")
	bob.expectState(func(m msg) bool { return m.Talker == nil && listenerNames(m) == "Bob" })
	bob.send(`{"type":"floor_request"}`)
	bob.expect("floor_granted")
}

func TestLiveTalkTimeLimit(t *testing.T) {
	srv := liveServer(t, 500*time.Millisecond)
	alice := connect(t, srv, "Alice")
	bob := connect(t, srv, "Bob")
	alice.send(`{"type":"tune","frequency":"alpha"}`)
	bob.send(`{"type":"tune","frequency":"alpha"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice,Bob" })
	alice.send(`{"type":"floor_request"}`)
	alice.expect("floor_granted")

	if m := alice.expect("floor_revoked"); m.Reason != "time limit" {
		t.Fatalf("reason = %q", m.Reason)
	}
	bob.expectState(func(m msg) bool { return m.Talker == nil })
}

func TestRESTLeaveUntunesLiveDevice(t *testing.T) {
	srv := liveServer(t, time.Minute)
	alice := connect(t, srv, "Alice")
	alice.send(`{"type":"tune","frequency":"alpha"}`)
	alice.expectState(func(m msg) bool { return listenerNames(m) == "Alice" })

	req, _ := http.NewRequest(http.MethodPost, srv.URL+"/v1/frequencies/alpha/leave", nil)
	req.Header.Set("Authorization", "Bearer "+alice.tok)
	resp, err := http.DefaultClient.Do(req)
	if err != nil || resp.StatusCode != 200 {
		t.Fatalf("leave: %v %v", err, resp)
	}
	resp.Body.Close()
	alice.expectState(func(m msg) bool { return m.Frequency == "" })
}
