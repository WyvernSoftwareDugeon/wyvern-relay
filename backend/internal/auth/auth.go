// Package auth provides development-only sign-in for The Keep.
//
// A device signs in with a display name and receives a random bearer token.
// Tokens live in memory and are lost when the server restarts. There are no
// passwords and no accounts yet: this is NOT real authentication and must be
// replaced before anyone outside the project uses the server.
package auth

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"errors"
	"fmt"
	"net/http"
	"strings"
	"sync"
	"unicode/utf8"
)

// MaxDisplayNameLen is the longest display name accepted, in characters.
const MaxDisplayNameLen = 32

// ErrInvalidName is returned for an empty or too-long display name.
var ErrInvalidName = fmt.Errorf("display name must be 1 to %d characters", MaxDisplayNameLen)

// User is a signed-in device user.
type User struct {
	ID          string `json:"id"`
	DisplayName string `json:"displayName"`
}

// Store keeps issued tokens in memory. It is safe for concurrent use.
type Store struct {
	mu      sync.RWMutex
	byToken map[string]User
	nextID  int
}

// NewStore returns an empty token store.
func NewStore() *Store {
	return &Store{byToken: make(map[string]User)}
}

// SignIn creates a user with the given display name and returns a new token.
func (s *Store) SignIn(displayName string) (string, User, error) {
	name := strings.TrimSpace(displayName)
	if name == "" || utf8.RuneCountInString(name) > MaxDisplayNameLen {
		return "", User{}, ErrInvalidName
	}
	token, err := newToken()
	if err != nil {
		return "", User{}, err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	s.nextID++
	u := User{ID: fmt.Sprintf("u%d", s.nextID), DisplayName: name}
	s.byToken[token] = u
	return token, u, nil
}

// Lookup returns the user for a token.
func (s *Store) Lookup(token string) (User, bool) {
	s.mu.RLock()
	defer s.mu.RUnlock()
	u, ok := s.byToken[token]
	return u, ok
}

func newToken() (string, error) {
	b := make([]byte, 32)
	if _, err := rand.Read(b); err != nil {
		return "", errors.New("could not generate token")
	}
	return hex.EncodeToString(b), nil
}

type ctxKey struct{}

// UserFrom returns the user that Require attached to the request context.
func UserFrom(ctx context.Context) (User, bool) {
	u, ok := ctx.Value(ctxKey{}).(User)
	return u, ok
}

// Require rejects requests without a valid "Authorization: Bearer <token>"
// header with 401, and otherwise attaches the user to the request context.
func (s *Store) Require(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		token, ok := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
		if !ok {
			unauthorized(w)
			return
		}
		u, found := s.Lookup(strings.TrimSpace(token))
		if !found {
			unauthorized(w)
			return
		}
		next.ServeHTTP(w, r.WithContext(context.WithValue(r.Context(), ctxKey{}, u)))
	})
}

func unauthorized(w http.ResponseWriter) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusUnauthorized)
	w.Write([]byte(`{"error":"sign in required"}` + "\n"))
}
