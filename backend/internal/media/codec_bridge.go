package media

// Android's Java player negotiates codecs. Use H.264 in Go requests whose
// quality selection otherwise depends on a desktop hardware probe.
func SupportsHEVCHardware() bool { return false }
func SupportsAV1Hardware() bool  { return false }
