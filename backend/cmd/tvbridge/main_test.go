package main

import (
	"bytes"
	"encoding/json"
	"strings"
	"testing"
)

func TestBridgeProtocolRecoversFromMalformedRequest(t *testing.T) {
	input := strings.NewReader("not json\n{\"method\":\"info\"}\n{\"method\":\"search\",\"page\":500}\n")
	var output bytes.Buffer
	if err := serve(input, &output); err != nil {
		t.Fatal(err)
	}
	decoder := json.NewDecoder(&output)
	for i := 0; i < 3; i++ {
		var got response
		if err := decoder.Decode(&got); err != nil {
			t.Fatal(err)
		}
		if i == 1 {
			if got.Data != "mydouyin-tv-bridge/1" || got.Error != "" {
				t.Fatalf("info response: %#v", got)
			}
		} else if got.Error == "" {
			t.Fatalf("expected input error: %#v", got)
		}
	}
}

func TestVideoID(t *testing.T) {
	if !isPositiveID("7363986544568861234") || isPositiveID("0") || isPositiveID("../836") {
		t.Fatal("unexpected video ID validation")
	}
}
