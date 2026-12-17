package frequencies

import (
	"reflect"
	"sync"
	"testing"
)

func TestListStartsEmpty(t *testing.T) {
	s := NewStore(Defaults())
	got := s.List("u1")
	if len(got) != 3 {
		t.Fatalf("len = %d, want 3", len(got))
	}
	for _, v := range got {
		if v.Members != 0 || v.Joined {
			t.Errorf("%s: members=%d joined=%v, want 0/false", v.ID, v.Members, v.Joined)
		}
	}
	if got[0].ID != "alpha" || got[2].ID != "command" {
		t.Errorf("order = %s..%s, want alpha..command", got[0].ID, got[2].ID)
	}
}

func TestJoinAndLeave(t *testing.T) {
	s := NewStore(Defaults())

	v, err := s.Join("alpha", "u1")
	if err != nil || !v.Joined || v.Members != 1 {
		t.Fatalf("Join = %+v, %v", v, err)
	}
	// Joining twice does not double count.
	if v, _ = s.Join("alpha", "u1"); v.Members != 1 {
		t.Fatalf("members after second join = %d, want 1", v.Members)
	}
	s.Join("alpha", "u2")

	// u2 sees the count but is joined itself; u3 is not.
	for _, f := range s.List("u3") {
		if f.ID == "alpha" && (f.Members != 2 || f.Joined) {
			t.Fatalf("u3 view = %+v", f)
		}
	}
	if m, _ := s.Members("alpha"); !reflect.DeepEqual(m, []string{"u1", "u2"}) {
		t.Fatalf("Members = %v", m)
	}

	v, err = s.Leave("alpha", "u1")
	if err != nil || v.Joined || v.Members != 1 {
		t.Fatalf("Leave = %+v, %v", v, err)
	}
	// Leaving again is fine.
	if _, err = s.Leave("alpha", "u1"); err != nil {
		t.Fatalf("second Leave err = %v", err)
	}
}

func TestUnknownFrequency(t *testing.T) {
	s := NewStore(Defaults())
	if _, err := s.Join("nope", "u1"); err != ErrNotFound {
		t.Errorf("Join err = %v", err)
	}
	if _, err := s.Leave("nope", "u1"); err != ErrNotFound {
		t.Errorf("Leave err = %v", err)
	}
	if _, err := s.Members("nope"); err != ErrNotFound {
		t.Errorf("Members err = %v", err)
	}
}

func TestConcurrentJoins(t *testing.T) {
	s := NewStore(Defaults())
	var wg sync.WaitGroup
	for i := 0; i < 100; i++ {
		wg.Add(1)
		go func(i int) {
			defer wg.Done()
			s.Join("bravo", string(rune('A'+i%50)))
		}(i)
	}
	wg.Wait()
	if m, _ := s.Members("bravo"); len(m) != 50 {
		t.Fatalf("members = %d, want 50", len(m))
	}
}
