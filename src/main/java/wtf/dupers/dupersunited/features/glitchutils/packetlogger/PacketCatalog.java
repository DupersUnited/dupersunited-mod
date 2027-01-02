package wtf.dupers.dupersunited.features.glitchutils.packetlogger;

import net.minecraft.network.protocol.Packet;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

final class PacketCatalog {
    private static final String ROOT = "net/minecraft/network/protocol/";
    private static final String[] PACKAGES = {
        "handshake", "status", "login", "configuration", "common", "cookie", "game"
    };
    private static List<Class<?>> packetClasses;

    private PacketCatalog() {}

    static synchronized List<Class<?>> packetClasses() {
        if (packetClasses != null) return packetClasses;
        Set<String> names = new LinkedHashSet<>();

        try {
            URL source = Packet.class.getProtectionDomain().getCodeSource().getLocation();
            Path path = Path.of(source.toURI());
            if (Files.isDirectory(path)) {
                scanDirectory(path, names);
            } else if (Files.isRegularFile(path)) {
                scanJar(path.toFile(), names);
            }
        } catch (Exception ignored) {
            //nope ignroe
        }

        scanPackageResources(names);
        ClassLoader loader = Packet.class.getClassLoader();
        List<Class<?>> found = new ArrayList<>();
        for (String name : names) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                if (type != Packet.class && Packet.class.isAssignableFrom(type)
                    && !type.isInterface() && !Modifier.isAbstract(type.getModifiers())) found.add(type);
            } catch (LinkageError | ClassNotFoundException ignored) {
                //ignore
            }
        }
        found.sort((a, b) -> a.getSimpleName().compareToIgnoreCase(b.getSimpleName()));
        packetClasses = List.copyOf(found);
        return packetClasses;
    }

    private static void scanDirectory(Path root, Set<String> names) throws IOException {
        for (String packetPackage : PACKAGES) {
            Path folder = root.resolve(ROOT + packetPackage);
            if (!Files.isDirectory(folder)) continue;
            try (var paths = Files.walk(folder)) {
                paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                    String relative = root.relativize(p).toString().replace(File.separatorChar, '.');
                    names.add(relative.substring(0, relative.length() - 6));
                });
            }
        }
    }

    private static void scanJar(File file, Set<String> names) throws IOException {
        try (JarFile jar = new JarFile(file)) {
            scanJar(jar, names);
        }
    }

    private static void scanJar(JarFile jar, Set<String> names) {
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            String name = entries.nextElement().getName();
            if (!name.startsWith(ROOT) || !name.endsWith(".class")) continue;
            String rest = name.substring(ROOT.length());
            int slash = rest.indexOf('/');
            if (slash < 0 || !isPacketPackage(rest.substring(0, slash))) continue;
            names.add(name.substring(0, name.length() - 6).replace('/', '.'));
        }
    }

    private static boolean isPacketPackage(String name) {
        for (String packetPackage : PACKAGES) if (packetPackage.equals(name)) return true;
        return false;
    }

    private static void scanPackageResources(Set<String> names) {
        ClassLoader loader = Packet.class.getClassLoader();
        for (String packetPackage : PACKAGES) {
            String resource = ROOT + packetPackage;
            try {
                Enumeration<URL> urls = loader.getResources(resource);
                while (urls.hasMoreElements()) {
                    URL url = urls.nextElement();
                    if ("file".equals(url.getProtocol())) {
                        scanDirectory(Path.of(url.toURI()).getParent().getParent().getParent()
                            .getParent().getParent(), names);
                    } else if ("jar".equals(url.getProtocol())) {
                        scanJar(((JarURLConnection) url.openConnection()).getJarFile(), names);
                    }
                }
            } catch (Exception ignored) {
                //ignore again again
            }
        }
    }
}
