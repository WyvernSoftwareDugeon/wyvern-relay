package main

import (
	"encoding/json"
	"errors"
	"net/http"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/auth"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/firelink"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/frequencies"
)

// maxBodyBytes caps request bodies; nothing in the API needs more.
const maxBodyBytes = 4 << 10

// newMux wires up every HTTP route.
//
//	GET  /healthz                        "ok"
//	GET  /version                        {"version"}
//	POST /v1/session                     {"displayName"} -> {"token","user"}   (dev sign-in)
//	GET  /v1/me                          {"id","displayName"}                 (auth)
//	GET  /v1/frequencies                 {"frequencies":[...]}                (auth)
//	POST /v1/frequencies/{id}/join       frequency view                       (auth)
//	POST /v1/frequencies/{id}/leave      frequency view                       (auth)
//	GET  /v1/live                        WebSocket, see package firelink      (auth)
func newMux(users *auth.Store, freqs *frequencies.Store, hub *firelink.Hub) *http.ServeMux {
	mux := http.NewServeMux()

	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.Write([]byte("ok"))
	})
	mux.HandleFunc("GET /version", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"version": version})
	})

	mux.HandleFunc("POST /v1/session", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			DisplayName string `json:"displayName"`
		}
		r.Body = http.MaxBytesReader(w, r.Body, maxBodyBytes)
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			writeError(w, http.StatusBadRequest, "invalid JSON body")
			return
		}
		token, u, err := users.SignIn(req.DisplayName)
		if errors.Is(err, auth.ErrInvalidName) {
			writeError(w, http.StatusBadRequest, err.Error())
			return
		}
		if err != nil {
			writeError(w, http.StatusInternalServerError, "sign-in failed")
			return
		}
		writeJSON(w, http.StatusCreated, map[string]any{"token": token, "user": u})
	})

	protected := func(pattern string, h http.HandlerFunc) {
		mux.Handle(pattern, users.Require(h))
	}

	protected("GET /v1/me", func(w http.ResponseWriter, r *http.Request) {
		u, _ := auth.UserFrom(r.Context())
		writeJSON(w, http.StatusOK, u)
	})
	protected("GET /v1/frequencies", func(w http.ResponseWriter, r *http.Request) {
		u, _ := auth.UserFrom(r.Context())
		writeJSON(w, http.StatusOK, map[string]any{"frequencies": freqs.List(u.ID)})
	})
	protected("POST /v1/frequencies/{id}/join", func(w http.ResponseWriter, r *http.Request) {
		u, _ := auth.UserFrom(r.Context())
		v, err := freqs.Join(r.PathValue("id"), u.ID)
		writeView(w, v, err)
		if err == nil {
			hub.FrequenciesChanged()
		}
	})
	protected("POST /v1/frequencies/{id}/leave", func(w http.ResponseWriter, r *http.Request) {
		u, _ := auth.UserFrom(r.Context())
		v, err := freqs.Leave(r.PathValue("id"), u.ID)
		writeView(w, v, err)
		if err == nil {
			hub.Left(v.ID, u.ID)
		}
	})

	mux.Handle("GET /v1/live", users.Require(hub))

	return mux
}

func writeView(w http.ResponseWriter, v frequencies.View, err error) {
	switch {
	case errors.Is(err, frequencies.ErrNotFound):
		writeError(w, http.StatusNotFound, err.Error())
	case err != nil:
		writeError(w, http.StatusInternalServerError, "update failed")
	default:
		writeJSON(w, http.StatusOK, v)
	}
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	json.NewEncoder(w).Encode(v)
}

func writeError(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]string{"error": msg})
}
