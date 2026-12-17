package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/auth"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/dragonsbreath"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/firelink"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/frequencies"
)

func testMux() *http.ServeMux {
	freqs := frequencies.NewStore(frequencies.Defaults())
	hub := firelink.NewHub(freqs, dragonsbreath.NewFloor(dragonsbreath.DefaultMaxTalk))
	return newMux(auth.NewStore(), freqs, hub)
}

// do sends a request and returns the recorder.
func do(t *testing.T, h http.Handler, method, path, token, body string) *httptest.ResponseRecorder {
	t.Helper()
	req := httptest.NewRequest(method, path, strings.NewReader(body))
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	return rec
}

func decode[T any](t *testing.T, rec *httptest.ResponseRecorder) T {
	t.Helper()
	var v T
	if err := json.Unmarshal(rec.Body.Bytes(), &v); err != nil {
		t.Fatalf("invalid JSON %q: %v", rec.Body.String(), err)
	}
	return v
}

func signIn(t *testing.T, h http.Handler, name string) string {
	t.Helper()
	rec := do(t, h, http.MethodPost, "/v1/session", "", `{"displayName":"`+name+`"}`)
	if rec.Code != http.StatusCreated {
		t.Fatalf("sign-in status = %d: %s", rec.Code, rec.Body)
	}
	return decode[struct{ Token string }](t, rec).Token
}

func TestHealthz(t *testing.T) {
	rec := do(t, testMux(), http.MethodGet, "/healthz", "", "")
	if rec.Code != http.StatusOK || rec.Body.String() != "ok" {
		t.Fatalf("got %d %q", rec.Code, rec.Body)
	}
}

func TestHealthzRejectsPost(t *testing.T) {
	if rec := do(t, testMux(), http.MethodPost, "/healthz", "", ""); rec.Code != http.StatusMethodNotAllowed {
		t.Fatalf("status = %d, want 405", rec.Code)
	}
}

func TestVersion(t *testing.T) {
	rec := do(t, testMux(), http.MethodGet, "/version", "", "")
	if got := decode[map[string]string](t, rec)["version"]; got != version {
		t.Fatalf("version = %q, want %q", got, version)
	}
}

func TestListenAddr(t *testing.T) {
	t.Setenv("KEEP_ADDR", "")
	if got := listenAddr(); got != defaultAddr {
		t.Fatalf("default = %q, want %q", got, defaultAddr)
	}
	t.Setenv("KEEP_ADDR", "127.0.0.1:9999")
	if got := listenAddr(); got != "127.0.0.1:9999" {
		t.Fatalf("override = %q", got)
	}
}

func TestSessionValidation(t *testing.T) {
	h := testMux()
	for _, body := range []string{"", "not json", `{"displayName":""}`, `{"displayName":"` + strings.Repeat("x", 33) + `"}`} {
		if rec := do(t, h, http.MethodPost, "/v1/session", "", body); rec.Code != http.StatusBadRequest {
			t.Errorf("body %q: status = %d, want 400", body, rec.Code)
		}
	}
}

func TestProtectedRoutesNeedToken(t *testing.T) {
	h := testMux()
	for _, r := range []struct{ method, path string }{
		{http.MethodGet, "/v1/me"},
		{http.MethodGet, "/v1/frequencies"},
		{http.MethodPost, "/v1/frequencies/alpha/join"},
		{http.MethodPost, "/v1/frequencies/alpha/leave"},
		{http.MethodGet, "/v1/live"},
	} {
		if rec := do(t, h, r.method, r.path, "", ""); rec.Code != http.StatusUnauthorized {
			t.Errorf("%s %s: status = %d, want 401", r.method, r.path, rec.Code)
		}
		if rec := do(t, h, r.method, r.path, "bogus", ""); rec.Code != http.StatusUnauthorized {
			t.Errorf("%s %s with bad token: status = %d, want 401", r.method, r.path, rec.Code)
		}
	}
}

func TestFrequencyFlow(t *testing.T) {
	h := testMux()
	alice := signIn(t, h, "Alice")
	bob := signIn(t, h, "Bob")

	me := decode[auth.User](t, do(t, h, http.MethodGet, "/v1/me", alice, ""))
	if me.DisplayName != "Alice" {
		t.Fatalf("me = %+v", me)
	}

	type list struct{ Frequencies []frequencies.View }
	if l := decode[list](t, do(t, h, http.MethodGet, "/v1/frequencies", alice, "")); len(l.Frequencies) != 3 {
		t.Fatalf("frequencies = %+v", l)
	}

	rec := do(t, h, http.MethodPost, "/v1/frequencies/alpha/join", alice, "")
	if v := decode[frequencies.View](t, rec); rec.Code != 200 || !v.Joined || v.Members != 1 {
		t.Fatalf("join = %d %+v", rec.Code, v)
	}
	do(t, h, http.MethodPost, "/v1/frequencies/alpha/join", bob, "")

	// Alice sees two members on Alpha and that she has joined.
	for _, f := range decode[list](t, do(t, h, http.MethodGet, "/v1/frequencies", alice, "")).Frequencies {
		if f.ID == "alpha" && (f.Members != 2 || !f.Joined) {
			t.Fatalf("alpha for alice = %+v", f)
		}
	}

	rec = do(t, h, http.MethodPost, "/v1/frequencies/alpha/leave", alice, "")
	if v := decode[frequencies.View](t, rec); v.Joined || v.Members != 1 {
		t.Fatalf("leave = %+v", v)
	}

	if rec := do(t, h, http.MethodPost, "/v1/frequencies/nope/join", alice, ""); rec.Code != http.StatusNotFound {
		t.Fatalf("unknown frequency status = %d, want 404", rec.Code)
	}
}
