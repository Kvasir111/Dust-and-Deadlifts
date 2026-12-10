import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;

/** One-time local export; prints file paths only, never credential values. */
class ExportGithubSigning {
    public static void main(String[] args) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        Path output = root.resolve(".local-tools/github-signing-secrets");
        if (Files.exists(output)) {
            throw new IllegalStateException("The private export folder already exists. Remove it before exporting again.");
        }
        Properties config = new Properties();
        try (var input = Files.newInputStream(root.resolve("keystore.properties"))) { config.load(input); }
        for (String field : List.of("storeFile", "storePassword", "keyAlias", "keyPassword")) {
            if (config.getProperty(field, "").isEmpty()) throw new IllegalArgumentException("Missing signing field: " + field);
        }
        char[] storePassword = config.getProperty("storePassword").toCharArray();
        char[] keyPassword = config.getProperty("keyPassword").toCharArray();
        try {
            Path keyPath = root.resolve(config.getProperty("storeFile")).normalize();
            KeyStore keyStore = KeyStore.getInstance(keyPath.toFile(), storePassword);
            String alias = config.getProperty("keyAlias");
            if (keyStore.getKey(alias, keyPassword) == null) throw new IllegalArgumentException("The configured alias has no signing key");
            String fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(keyStore.getCertificate(alias).getEncoded()));
            if (!fingerprint.equals(Files.readString(root.resolve(".github/release-signing.sha256")).trim())) {
                throw new IllegalArgumentException("The configured key does not match the established app signing certificate");
            }
            Map<String, String> secrets = new LinkedHashMap<>();
            secrets.put("ANDROID_KEYSTORE_BASE64", Base64.getEncoder().encodeToString(Files.readAllBytes(keyPath)));
            secrets.put("ANDROID_STORE_PASSWORD", config.getProperty("storePassword"));
            secrets.put("ANDROID_KEY_ALIAS", alias);
            secrets.put("ANDROID_KEY_PASSWORD", config.getProperty("keyPassword"));
            Files.createDirectories(output.getParent());
            Files.createDirectory(output, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            try {
                for (var secret : secrets.entrySet()) {
                    Path target = output.resolve(secret.getKey() + ".txt");
                    Files.createFile(target, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                    Files.writeString(target, secret.getValue());
                }
            } catch (Exception error) {
                for (String name : secrets.keySet()) Files.deleteIfExists(output.resolve(name + ".txt"));
                Files.deleteIfExists(output);
                throw error;
            }
            System.out.println("Private GitHub secret files created; copy their contents only into GitHub Actions secrets:");
            for (String name : secrets.keySet()) System.out.println(output.resolve(name + ".txt"));
        } finally {
            Arrays.fill(storePassword, '\0');
            Arrays.fill(keyPassword, '\0');
            config.clear();
        }
    }
}
