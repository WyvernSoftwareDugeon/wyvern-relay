package dragonsbreath

import (
	"testing"
	"time"
)

// testFloor returns a floor whose clock the test controls.
func testFloor() (*Floor, *time.Time) {
	f := NewFloor(10 * time.Second)
	clock := time.Date(2026, 1, 1, 0, 0, 0, 0, time.UTC)
	f.now = func() time.Time { return clock }
	return f, &clock
}

func TestGrantAndDeny(t *testing.T) {
	f, _ := testFloor()
	if ok, h := f.Request("alpha", "u1"); !ok || h != "u1" {
		t.Fatalf("first request = %v %q", ok, h)
	}
	if ok, h := f.Request("alpha", "u2"); ok || h != "u1" {
		t.Fatalf("second user = %v %q, want denied with holder u1", ok, h)
	}
	if ok, _ := f.Request("alpha", "u1"); !ok {
		t.Fatal("holder asking again should stay granted")
	}
	if ok, _ := f.Request("bravo", "u2"); !ok {
		t.Fatal("other frequency should be independent")
	}
	if !f.IsTalking("alpha", "u1") || f.IsTalking("alpha", "u2") {
		t.Fatal("IsTalking wrong")
	}
}

func TestRelease(t *testing.T) {
	f, _ := testFloor()
	f.Request("alpha", "u1")
	if f.Release("alpha", "u2") {
		t.Fatal("non-holder must not release")
	}
	if !f.Release("alpha", "u1") {
		t.Fatal("holder release should report true")
	}
	if _, held := f.Holder("alpha"); held {
		t.Fatal("floor should be free")
	}
	if ok, _ := f.Request("alpha", "u2"); !ok {
		t.Fatal("u2 should get the free floor")
	}
}

func TestTimeLimit(t *testing.T) {
	f, clock := testFloor()
	f.Request("alpha", "u1")
	*clock = clock.Add(4 * time.Second)
	if got := f.Remaining("alpha"); got != 6*time.Second {
		t.Fatalf("Remaining = %v, want 6s", got)
	}
	// Asking again does not restart the clock.
	f.Request("alpha", "u1")
	*clock = clock.Add(6 * time.Second)

	if f.IsTalking("alpha", "u1") {
		t.Fatal("holder past the limit must not be talking")
	}
	exp := f.Expire()
	if len(exp) != 1 || exp[0] != (Expiry{"alpha", "u1"}) {
		t.Fatalf("Expire = %+v", exp)
	}
	if len(f.Expire()) != 0 {
		t.Fatal("second Expire should be empty")
	}
}

func TestExpiredHolderCanBeOvertaken(t *testing.T) {
	f, clock := testFloor()
	f.Request("alpha", "u1")
	*clock = clock.Add(11 * time.Second)
	if ok, _ := f.Request("alpha", "u2"); !ok {
		t.Fatal("expired holder should not block others")
	}
}
