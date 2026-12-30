package ma.n3awen.notification.event;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeType;

/**
 * Accès aux exemples de référence docs/events/examples/ (un fichier par topic, N3W-43) et comparaison de formes.
 * Les exemples sont la source unique du contrat : les deux services les lisent au lieu d'en garder une copie.
 */
final class EventExamples {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private EventExamples() {
    }

    /** Dossier docs/events/examples, trouvé en remontant depuis le dossier du module (Maven ou IDE). */
    static Path dir() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve("docs/events/examples");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("docs/events/examples introuvable : lancer les tests depuis le dépôt n3awen");
    }

    /** Les topics qui ont un exemple (nom du fichier sans « .v1.json »). */
    static TreeSet<String> topics() throws IOException {
        try (Stream<Path> files = Files.list(dir())) {
            TreeSet<String> topics = new TreeSet<>();
            files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".v1.json"))
                    .forEach(n -> topics.add(n.substring(0, n.length() - ".v1.json".length())));
            return topics;
        }
    }

    static InputStream stream(String topic) throws IOException {
        return Files.newInputStream(dir().resolve(topic + ".v1.json"));
    }

    static JsonNode read(String topic) throws IOException {
        try (InputStream in = stream(topic)) {
            return MAPPER.readTree(in);
        }
    }

    /**
     * Différences de forme entre le JSON de référence et le JSON réel : champ absent, champ en trop, type
     * différent. Les valeurs ne comptent pas, et null va avec tout type (un champ facultatif peut être vide).
     */
    static List<String> shapeDifferences(String path, JsonNode expected, JsonNode actual) {
        List<String> differences = new ArrayList<>();
        compare(path, expected, actual, differences);
        return differences;
    }

    private static void compare(String path, JsonNode expected, JsonNode actual, List<String> out) {
        JsonNodeType e = expected.getNodeType();
        JsonNodeType a = actual.getNodeType();
        if (e == JsonNodeType.NULL || a == JsonNodeType.NULL) {
            return;
        }
        if (e != a) {
            out.add(path + " : type " + a + " au lieu de " + e);
            return;
        }
        if (e == JsonNodeType.OBJECT) {
            TreeSet<String> expectedKeys = new TreeSet<>();
            expected.properties().forEach(entry -> expectedKeys.add(entry.getKey()));
            TreeSet<String> actualKeys = new TreeSet<>();
            actual.properties().forEach(entry -> actualKeys.add(entry.getKey()));
            for (String key : expectedKeys) {
                if (!actualKeys.contains(key)) {
                    out.add(path + "." + key + " : champ du contrat absent");
                } else {
                    compare(path + "." + key, expected.get(key), actual.get(key), out);
                }
            }
            for (String key : actualKeys) {
                if (!expectedKeys.contains(key)) {
                    out.add(path + "." + key + " : champ absent du contrat (à ajouter dans docs/events)");
                }
            }
        } else if (e == JsonNodeType.ARRAY && expected.size() > 0 && actual.size() > 0) {
            compare(path + "[]", expected.get(0), actual.get(0), out);
        }
    }
}
