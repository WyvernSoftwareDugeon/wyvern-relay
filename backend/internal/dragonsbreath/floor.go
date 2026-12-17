// Package dragonsbreath decides who may talk. Each frequency has a "floor":
// at most one user holds it at a time, and only the holder's audio is relayed.
// A holder loses the floor when they release it, disconnect, or talk longer
// than the time limit.
package dragonsbreath

import (
	"sort"
	"sync"
	"time"
)

// DefaultMaxTalk is how long one transmission may last.
const DefaultMaxTalk = 60 * time.Second

type holder struct {
	userID string
	since  time.Time
}

// Expiry records a holder whose time ran out.
type Expiry struct {
	Frequency string
	UserID    string
}

// Floor tracks the talker on every frequency. It is safe for concurrent use.
type Floor struct {
	mu      sync.Mutex
	holders map[string]holder // frequency ID -> holder
	maxTalk time.Duration
	now     func() time.Time
}

// NewFloor returns a floor with the given talk limit.
func NewFloor(maxTalk time.Duration) *Floor {
	return &Floor{holders: make(map[string]holder), maxTalk: maxTalk, now: time.Now}
}

// Request asks for the floor on a frequency. It is granted if the floor is
// free, its holder's time has run out, or userID already holds it (which does
// not restart the clock). Otherwise it returns false and the current holder.
func (f *Floor) Request(freq, userID string) (granted bool, holderID string) {
	f.mu.Lock()
	defer f.mu.Unlock()
	now := f.now()
	h, held := f.holders[freq]
	switch {
	case held && h.userID == userID:
		return true, userID
	case held && now.Sub(h.since) < f.maxTalk:
		return false, h.userID
	}
	f.holders[freq] = holder{userID: userID, since: now}
	return true, userID
}

// Release gives up the floor. It reports whether userID was the holder.
func (f *Floor) Release(freq, userID string) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	if h, ok := f.holders[freq]; ok && h.userID == userID {
		delete(f.holders, freq)
		return true
	}
	return false
}

// Holder returns who holds the floor on a frequency, ignoring expiry.
func (f *Floor) Holder(freq string) (string, bool) {
	f.mu.Lock()
	defer f.mu.Unlock()
	h, ok := f.holders[freq]
	return h.userID, ok
}

// IsTalking reports whether userID holds the floor on freq and is within the
// time limit. Audio is only relayed while this is true.
func (f *Floor) IsTalking(freq, userID string) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	h, ok := f.holders[freq]
	return ok && h.userID == userID && f.now().Sub(h.since) < f.maxTalk
}

// Remaining returns how long the holder of freq may still talk.
func (f *Floor) Remaining(freq string) time.Duration {
	f.mu.Lock()
	defer f.mu.Unlock()
	h, ok := f.holders[freq]
	if !ok {
		return 0
	}
	if left := f.maxTalk - f.now().Sub(h.since); left > 0 {
		return left
	}
	return 0
}

// Expire removes every holder whose time has run out and returns them,
// sorted by frequency.
func (f *Floor) Expire() []Expiry {
	f.mu.Lock()
	defer f.mu.Unlock()
	now := f.now()
	var out []Expiry
	for freq, h := range f.holders {
		if now.Sub(h.since) >= f.maxTalk {
			delete(f.holders, freq)
			out = append(out, Expiry{Frequency: freq, UserID: h.userID})
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Frequency < out[j].Frequency })
	return out
}
