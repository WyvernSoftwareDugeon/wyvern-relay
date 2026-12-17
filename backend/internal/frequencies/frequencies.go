// Package frequencies manages talk channels ("frequencies") and who has
// joined them. Everything is held in memory and lost on restart.
package frequencies

import (
	"errors"
	"sort"
	"sync"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/squadrons"
)

// ErrNotFound is returned for an unknown frequency ID.
var ErrNotFound = errors.New("frequency not found")

// Frequency is a talk channel.
type Frequency struct {
	ID         string `json:"id"`
	Name       string `json:"name"`
	SquadronID string `json:"squadronId"`
}

// View is a frequency as seen by one user.
type View struct {
	Frequency
	Members int  `json:"members"`
	Joined  bool `json:"joined"`
}

// Defaults are the frequencies a fresh server starts with.
func Defaults() []Frequency {
	sq := squadrons.Default.ID
	return []Frequency{
		{ID: "alpha", Name: "Alpha", SquadronID: sq},
		{ID: "bravo", Name: "Bravo", SquadronID: sq},
		{ID: "command", Name: "Command", SquadronID: sq},
	}
}

// Store holds frequencies and their members. It is safe for concurrent use.
type Store struct {
	mu      sync.RWMutex
	freqs   []Frequency                // in display order
	members map[string]map[string]bool // frequency ID -> user IDs
}

// NewStore returns a store with the given frequencies and no members.
func NewStore(freqs []Frequency) *Store {
	s := &Store{
		freqs:   append([]Frequency(nil), freqs...),
		members: make(map[string]map[string]bool, len(freqs)),
	}
	for _, f := range freqs {
		s.members[f.ID] = make(map[string]bool)
	}
	return s
}

// List returns every frequency as seen by userID.
func (s *Store) List(userID string) []View {
	s.mu.RLock()
	defer s.mu.RUnlock()
	out := make([]View, 0, len(s.freqs))
	for _, f := range s.freqs {
		out = append(out, s.view(f, userID))
	}
	return out
}

// Join adds userID to a frequency. Joining twice is not an error.
func (s *Store) Join(id, userID string) (View, error) {
	return s.update(id, userID, true)
}

// Leave removes userID from a frequency. Leaving one you are not on is not
// an error.
func (s *Store) Leave(id, userID string) (View, error) {
	return s.update(id, userID, false)
}

// Members returns the user IDs on a frequency, sorted.
func (s *Store) Members(id string) ([]string, error) {
	s.mu.RLock()
	defer s.mu.RUnlock()
	m, ok := s.members[id]
	if !ok {
		return nil, ErrNotFound
	}
	out := make([]string, 0, len(m))
	for u := range m {
		out = append(out, u)
	}
	sort.Strings(out)
	return out, nil
}

func (s *Store) update(id, userID string, join bool) (View, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	m, ok := s.members[id]
	if !ok {
		return View{}, ErrNotFound
	}
	if join {
		m[userID] = true
	} else {
		delete(m, userID)
	}
	for _, f := range s.freqs {
		if f.ID == id {
			return s.view(f, userID), nil
		}
	}
	return View{}, ErrNotFound
}

// view must be called with s.mu held.
func (s *Store) view(f Frequency, userID string) View {
	m := s.members[f.ID]
	return View{Frequency: f, Members: len(m), Joined: m[userID]}
}
