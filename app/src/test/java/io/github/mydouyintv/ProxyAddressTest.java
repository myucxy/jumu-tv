package io.github.mydouyintv;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public final class ProxyAddressTest {
    @Test public void mixedProxyDefaultsToHttp() {
        assertEquals("http://192.168.9.10:7890", ProviderBridge.proxyUrl(" 192.168.9.10:7890 "));
        assertEquals("http://proxy.local:7890", ProviderBridge.proxyUrl("proxy.local:7890"));
        assertEquals("http://[fd00::10]:7890", ProviderBridge.proxyUrl("[fd00::10]:7890"));
    }

    @Test public void explicitProtocolsRemainUsable() {
        assertEquals("http://proxy.local:7890", ProviderBridge.proxyUrl("http://proxy.local:7890"));
        assertEquals("https://proxy.local:443", ProviderBridge.proxyUrl("HTTPS://proxy.local:443/"));
        assertEquals("socks5://proxy.local:1080", ProviderBridge.proxyUrl("socks5://proxy.local:1080"));
        assertEquals("socks5h://proxy.local:1080", ProviderBridge.proxyUrl("socks5h://proxy.local:1080"));
    }

    @Test public void invalidAddressesCannotReplaceAWorkingSetting() {
        for (String invalid : new String[]{"", "proxy.local", "proxy.local:0", "proxy.local:65536",
                "ftp://proxy.local:7890", "http://user@proxy.local:7890", "proxy.local:7890/path",
                "proxy.local:7890?query", "proxy.local:7890#fragment", "//proxy.local/path://bad"}) {
            assertThrows(invalid, IllegalArgumentException.class, () -> ProviderBridge.proxyUrl(invalid));
        }
    }
}
