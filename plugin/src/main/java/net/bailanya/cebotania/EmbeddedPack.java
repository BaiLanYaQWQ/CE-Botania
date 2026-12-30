package net.bailanya.cebotania;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.zip.ZipInputStream;
import org.bukkit.plugin.java.JavaPlugin;

/** AutoPack only. The regular build has no payload and never touches CraftEngine's files. */
final class EmbeddedPack {
    private static final String PAYLOAD = "cebotania/CE-Botania-pack.zip";
    enum Result { INSTALLED, CURRENT, UPDATED, PRESERVED }

    static void install(JavaPlugin plugin) {
        try (var payload = plugin.getResource(PAYLOAD)) {
            if (payload == null) return;
            var engine = plugin.getServer().getPluginManager().getPlugin("CraftEngine");
            if (engine == null) throw new IOException("CraftEngine is required for AutoPack");
            Path target = engine.getDataFolder().toPath().resolve("resources/botania");
            var result = install(payload, target, plugin.getDataFolder().toPath());
            if (result == Result.PRESERVED) {
                plugin.getLogger().warning("AutoPack PRESERVED " + target
                        + " 已保留手动安装或改动过的目录。要安装内置包，请停服并将旧目录移出 resources 后重启。");
            } else plugin.getLogger().info("AutoPack " + result + " " + target);
        } catch (IOException error) {
            throw new IllegalStateException("AutoPack 安装失败，检查 CraftEngine 目录和访问权限", error);
        }
    }

    static Result install(InputStream payload, Path target, Path data) throws IOException {
        // A marker outside resources allows safe upgrades only when all installed files are unchanged.
        Files.createDirectories(data);
        Files.createDirectories(target.getParent());
        Path marker = data.resolve("autopack.sha256");
        byte[] bytes = payload.readAllBytes();
        String archive = HexFormat.of().formatHex(sha256().digest(bytes));
        boolean exists = Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        boolean upgrade = false;
        if (exists) {
            if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) return Result.PRESERVED;
            try (var children = Files.list(target)) { upgrade = children.findAny().isPresent(); }
            if (upgrade) {
                if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) return Result.PRESERVED;
                var previous = Files.readAllLines(marker);
                if (previous.size() != 2 || !previous.get(1).equals(digest(target))) return Result.PRESERVED;
                if (previous.getFirst().equals(archive)) return Result.CURRENT;
            }
        }

        Path stage = Files.createTempDirectory(data, "pack-stage-");
        try {
            try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                    var file = stage.resolve(entry.getName()).normalize();
                    if (!file.startsWith(stage) || file.equals(stage)) throw new IOException("Invalid AutoPack entry");
                    if (entry.isDirectory()) Files.createDirectories(file);
                    else {
                        Files.createDirectories(file.getParent());
                        Files.copy(zip, file);
                    }
                }
            }
            for (String name : new String[]{"pack.yml", "configuration", "resourcepack", "blueprint"}) {
                if (!Files.exists(stage.resolve(name))) throw new IOException("Missing AutoPack component " + name);
            }
            String hash = digest(stage);
            Path backup = null;
            if (upgrade) {
                backup = Files.createTempDirectory(data, "pack-backup-").resolve("botania");
                Files.move(target, backup);
            } else if (exists) Files.delete(target); // Only an empty directory can be removed.
            try {
                Files.move(stage, target);
            } catch (IOException failure) {
                if (backup != null) Files.move(backup, target);
                throw failure;
            }
            Files.writeString(marker, archive + "\n" + hash + "\n");
            return upgrade ? Result.UPDATED : Result.INSTALLED;
        } finally {
            if (Files.exists(stage)) {
                try (var paths = Files.walk(stage)) {
                    for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
                }
            }
        }
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static String digest(Path root) throws IOException {
        var hash = sha256();
        try (var paths = Files.walk(root);
             var out = new java.io.DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash))) {
            for (Path file : paths.sorted().toList()) {
                if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) continue;
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return "unmanaged";
                out.writeUTF(root.relativize(file).toString());
                out.writeLong(Files.size(file));
                Files.copy(file, out);
            }
        }
        return HexFormat.of().formatHex(hash.digest());
    }
}
