// Command keep runs The Keep, the WYVERN // RELAY backend server.
package main

import (
	"encoding/json"
	"log"
	"net/http"
	"os"
)

// version is overridden at build time with:
//
//	go build -ldflags "-X main.version=0.1.0" ./cmd/keep
var version = "dev"

const defaultAddr = "127.0.0.1:8090"

// listenAddr returns the address to listen on. KEEP_ADDR overrides the
// local-only default.
func listenAddr() string {
	if a := os.Getenv("KEEP_ADDR"); a != "" {
		return a
	}
	return defaultAddr
}

func newMux() *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		w.Write([]byte("ok"))
	})
	mux.HandleFunc("GET /version", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(map[string]string{"version": version})
	})
	return mux
}

func main() {
	addr := listenAddr()
	log.Printf("The Keep %s listening on %s", version, addr)
	log.Fatal(http.ListenAndServe(addr, newMux()))
}
