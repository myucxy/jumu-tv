//go:build windows || darwin

package netproxy

// The bridge receives network configuration from its host environment.
func readSystemProxies() systemProxies { return systemProxies{} }
