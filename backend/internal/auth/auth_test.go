package auth

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestSignInAndLookup(t *testing.T) {
	s := NewStore()
	token, u, err := s.SignIn("  Daren  ")
	if err != nil {
		t.Fatal(err)
	}
	if u.DisplayName != "Daren" {
		t.Fatalf("name = %q, want trimmed %q", u.DisplayName, "Daren")
	}
	if len(token) != 64 {
		t.Fatalf("token length = %d, want 64 hex chars", len(token))
	}
	got, ok := s.Lookup(token)
	if !ok || got != u {
		t.Fatalf("Lookup = %+v, %v", got, ok)
	}
}

func TestSignInGivesDistinctUsersAndTokens(t *testing.T) {
	s := NewStore()
	t1, u1, _ := s.SignIn("A")
	t2, u2, _ := s.SignIn("A")
	if t1 == t2 || u1.ID == u2.ID {
		t.Fatal("two sign-ins must give different tokens and user IDs")
	}
}

func TestSignInRejectsBadNames(t *testing.T) {
	s := NewStore()
	for _, name := range []string{"", "   ", strings.Repeat("x", MaxDisplayNameLen+1)} {
		if _, _, err := s.SignIn(name); err != ErrInvalidName {
			t.Errorf("SignIn(%q) err = %v, want ErrInvalidName", name, err)
		}
	}
	if _, _, err := s.SignIn(strings.Repeat("é", MaxDisplayNameLen)); err != nil {
		t.Errorf("max-length multibyte name rejected: %v", err)
	}
}

func TestRequire(t *testing.T) {
	s := NewStore()
	token, u, _ := s.SignIn("Pilot")
	h := s.Require(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		got, ok := UserFrom(r.Context())
		if !ok || got != u {
			t.Errorf("UserFrom = %+v, %v", got, ok)
		}
		w.WriteHeader(http.StatusNoContent)
	}))

	cases := []struct {
		header string
		want   int
	}{
		{"", http.StatusUnauthorized},
		{"Bearer nope", http.StatusUnauthorized},
		{"Basic " + token, http.StatusUnauthorized},
		{"Bearer " + token, http.StatusNoContent},
	}
	for _, c := range cases {
		req := httptest.NewRequest(http.MethodGet, "/", nil)
		if c.header != "" {
			req.Header.Set("Authorization", c.header)
		}
		rec := httptest.NewRecorder()
		h.ServeHTTP(rec, req)
		if rec.Code != c.want {
			t.Errorf("header %q: status = %d, want %d", c.header, rec.Code, c.want)
		}
	}
}
