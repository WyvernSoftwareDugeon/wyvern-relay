package main

import (
"log"
"net/http"
)

func main() {
mux := http.NewServeMux()
mux.HandleFunc("/healthz", func(w http.ResponseWriter, r *http.Request) {
w.Write([]byte("ok"))
})
log.Println("The Keep listening on 127.0.0.1:8090")
log.Fatal(http.ListenAndServe("127.0.0.1:8090", mux))
}
