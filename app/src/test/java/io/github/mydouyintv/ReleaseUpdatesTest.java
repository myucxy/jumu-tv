package io.github.mydouyintv;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class ReleaseUpdatesTest {
    private static final String SHA256_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test public void comparesNumericStableVersionsAndSupersedesDevBuilds() {
        assertTrue(ReleaseUpdates.isNewer("v0.10.0", "0.9.9"));
        assertTrue(ReleaseUpdates.isNewer("v0.4.6", "0.4.6-dev"));
        assertFalse(ReleaseUpdates.isNewer("v0.4.6", "0.4.6"));
        assertFalse(ReleaseUpdates.isNewer("v0.4.5", "0.4.6-dev"));
        assertFalse(ReleaseUpdates.isNewer("v0.4.7-rc.1", "0.4.6"));
        assertFalse(ReleaseUpdates.isNewer("v0.004.7", "0.4.6"));
    }

    @Test public void acceptsOnlyThePublishedLengthAndDigest() throws Exception {
        ReleaseUpdates.Release release = new ReleaseUpdates.Release("v0.4.7", "0.4.7", 3, SHA256_ABC, "");
        File download = files.newFile();
        byte[] expected = "abc".getBytes(StandardCharsets.UTF_8);
        try (FileOutputStream output = new FileOutputStream(download)) {
            ReleaseUpdates.verifyAndWrite(new ByteArrayInputStream(expected), output, release);
        }
        assertArrayEquals(expected, Files.readAllBytes(download.toPath()));

        for (String invalid : new String[]{"ab", "abcd", "xyz"}) {
            try (FileOutputStream output = new FileOutputStream(download)) {
                assertThrows(IOException.class, () -> ReleaseUpdates.verifyAndWrite(
                        new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8)), output, release));
            }
        }
    }
}
