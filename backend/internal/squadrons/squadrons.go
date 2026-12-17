// Package squadrons defines squadrons: groups that own talk channels
// (frequencies). For now there is one built-in squadron and no way to
// create more.
package squadrons

// Squadron is a group of users and the frequencies they share.
type Squadron struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// Default is the built-in squadron every frequency belongs to for now.
var Default = Squadron{ID: "wyvern", Name: "Wyvern"}
