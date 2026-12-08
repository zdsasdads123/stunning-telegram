package ru.lunarix.pvo.hook;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Enumeration;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Copies bundled model files from the plugin jar into another plugin's folder without overwriting edits. */
public final class AssetInstaller {

    private AssetInstaller() {
    }

    /**
     * @param skipIfTargetExists copy nothing when {@code target} already exists (the admin owns that folder now)
     * @return number of files copied
     */
    public static int copy(File jar, String prefix, File target, boolean skipIfTargetExists, Logger log) {
        if (skipIfTargetExists && target.exists()) return 0;
        int copied = 0;
        try (ZipFile zip = new ZipFile(jar)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                File out = new File(target, entry.getName().substring(prefix.length()));
                if (out.exists()) continue;
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("cannot create " + parent);
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, out.toPath());
                }
                copied++;
            }
        } catch (IOException e) {
            log.log(Level.WARNING, "Не удалось скопировать модели в " + target.getPath(), e);
        }
        return copied;
    }
}
