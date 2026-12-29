package dev.anhuar;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.bukkit.configuration.file.YamlConfiguration;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;

import java.nio.file.Path;

// Downloads the MongoDB driver before the plugin loads, and only for servers
// that use it. Paper ignores a `libraries:` list in paper-plugin.yml, so this is
// the supported way. Gson and the SQLite driver already ship with the server.
@SuppressWarnings("UnstableApiUsage")
public class SizeChangeLoader implements PluginLoader {

    // Google's Maven Central mirror. Newer Paper versions complain about plugins
    // that use Maven Central directly; their constant for this URL is missing in
    // 1.21.4, hence the literal.
    private static final String MAVEN_MIRROR = "https://maven-central.storage-download.googleapis.com/maven2";

    @Override
    public void classloader(PluginClasspathBuilder classpath) {
        Path settings = classpath.getContext().getDataDirectory().resolve("setting.yml");
        String type = YamlConfiguration.loadConfiguration(settings.toFile()).getString("DATABASE.TYPE", "");
        if (!type.trim().equalsIgnoreCase("MONGODB")) {
            return;
        }

        MavenLibraryResolver resolver = new MavenLibraryResolver();
        resolver.addRepository(new RemoteRepository.Builder("central", "default", MAVEN_MIRROR).build());
        resolver.addDependency(new Dependency(new DefaultArtifact("org.mongodb:mongodb-driver-sync:4.11.1"), null));
        classpath.addLibrary(resolver);
    }
}
