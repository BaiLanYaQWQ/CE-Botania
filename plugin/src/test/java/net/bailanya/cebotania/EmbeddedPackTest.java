package net.bailanya.cebotania;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EmbeddedPackTest {
    @TempDir Path temp;

    private EmbeddedPack.Result install(String version, String extra) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            for (String file : List.of("pack.yml", "configuration/blocks.yml", "resourcepack/asset", "blueprint/model", extra)) {
                // 同版重启要使用字节一致的包，避免两次构造跨过 ZIP 时间戳边界。
                var entry = new ZipEntry(file);
                entry.setTime(0L);
                zip.putNextEntry(entry);
                zip.write(version.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return EmbeddedPack.install(new ByteArrayInputStream(bytes.toByteArray()), temp.resolve("ce/resources/botania"), temp.resolve("data"));
    }

    @Test void installRestartUpgradeAndEdit() throws IOException {
        Path target = temp.resolve("ce/resources/botania");
        Files.createDirectories(target);
        assertEquals(EmbeddedPack.Result.INSTALLED, install("v1", "old"));
        assertEquals(EmbeddedPack.Result.CURRENT, install("v1", "old"));
        assertThrows(IOException.class, () -> install("invalid", "../outside"));
        assertFalse(Files.exists(temp.resolve("data/outside")));
        assertEquals("v1", Files.readString(target.resolve("old")));
        assertEquals(EmbeddedPack.Result.UPDATED, install("v2", "new"));
        assertFalse(Files.exists(target.resolve("old")));
        try (var paths = Files.list(temp.resolve("data"))) {
            assertTrue(paths.anyMatch(p -> Files.exists(p.resolve("botania/old"))));
        }
        Files.writeString(target.resolve("configuration/blocks.yml"), "custom");
        assertEquals(EmbeddedPack.Result.PRESERVED, install("v3", "third"));
        assertEquals("custom", Files.readString(target.resolve("configuration/blocks.yml")));
        assertEquals("v2", Files.readString(target.resolve("pack.yml")));
        assertFalse(Files.exists(target.resolve("third")));
    }

    @Test void preserveManualInstallAndAddedFiles() throws IOException {
        var directory = Files.createDirectories(temp.resolve("ce/resources/botania"));
        var local = directory.resolve("local.yml");
        Files.writeString(local, "local");
        assertEquals(EmbeddedPack.Result.PRESERVED, install("v1", "new"));
        assertFalse(Files.exists(directory.resolve("pack.yml")));
        Files.delete(local);
        assertEquals(EmbeddedPack.Result.INSTALLED, install("v1", "new"));
        Files.writeString(local, "custom");
        assertEquals(EmbeddedPack.Result.PRESERVED, install("v2", "new"));
        assertEquals("custom", Files.readString(local));
    }
}
