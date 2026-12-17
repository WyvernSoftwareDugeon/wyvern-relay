// Command keep runs The Keep, the WYVERN // RELAY backend server.
package main

import (
	"context"
	"log"
	"net/http"
	"os"

	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/auth"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/dragonsbreath"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/firelink"
	"github.com/WyvernSoftwareDugeon/wyvern-relay/backend/internal/frequencies"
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

func main() {
	addr := listenAddr()
	freqs := frequencies.NewStore(frequencies.Defaults())
	hub := firelink.NewHub(freqs, dragonsbreath.NewFloor(dragonsbreath.DefaultMaxTalk))
	go hub.Run(context.Background())
	mux := newMux(auth.NewStore(), freqs, hub)
	log.Printf("The Keep %s listening on %s (dev sign-in, in-memory data)", version, addr)
	log.Fatal(http.ListenAndServe(addr, mux))
}
