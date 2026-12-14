package com.markushennig.homeguard.core.inventory;

import com.markushennig.homeguard.core.secret.SecretRef;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Loads {@code inventory.yaml}: parses it, rejects plain-text secrets, validates it against the JSON schema and binds
 * it to {@link Inventory}. Error messages name the location and what was expected, never the offending value.
 */
public class InventoryLoader {

    public static final String SCHEMA_RESOURCE = "/homeguard/inventory.schema.json";

    /** Fields whose value must always be a {@code ${ENV_VAR}} reference. */
    static final Set<String> SECRET_FIELDS = Set.of(
            "password", "token", "api_key", "client_id", "client_secret", "agent_token_hash", "heartbeat_url");

    private final YAMLMapper mapper = YAMLMapper.builder()
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private final Schema schema;

    public InventoryLoader() {
        try (InputStream in = InventoryLoader.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("inventory schema missing from classpath: " + SCHEMA_RESOURCE);
            }
            var config = SchemaRegistryConfig.builder().locale(Locale.ENGLISH).build();
            schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
                    builder -> builder.schemaRegistryConfig(config)).getSchema(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Inventory load(Path path) {
        String text;
        try {
            text = Files.readString(path, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            throw new InventoryException(path.toString(),
                    List.of("file not found (set HOMEGUARD_INVENTORY or homeguard.inventory to its location)"));
        } catch (IOException e) {
            throw new InventoryException(path.toString(), List.of("cannot read file: " + e.getClass().getSimpleName()));
        }
        return parse(text, path.toString());
    }

    public Inventory parse(String yaml, String source) {
        JsonNode tree;
        try {
            tree = mapper.readTree(yaml);
        } catch (JacksonException e) {
            var loc = e.getLocation();
            String where = loc == null ? "" : " at line " + loc.getLineNr() + ", column " + loc.getColumnNr();
            // the parser message may quote file content, so only the position is reported
            throw new InventoryException(source, List.of("YAML syntax error" + where));
        }
        if (tree == null || tree.isMissingNode() || tree.isNull()) {
            throw new InventoryException(source, List.of("file is empty"));
        }
        if (!tree.isObject()) {
            throw new InventoryException(source, List.of("<root>: expected a mapping"));
        }

        Set<String> problems = new LinkedHashSet<>();
        Set<String> secretPaths = new HashSet<>();
        findPlainSecrets(tree, "", problems, secretPaths);
        List<Error> errors = schema.validate(tree);
        Set<String> reported = new HashSet<>(secretPaths);
        errors.stream().filter(e -> !"oneOf".equals(e.getKeyword()))
                .forEach(e -> reported.add(format(e.getInstanceLocation())));
        for (Error error : errors) {
            String path = format(error.getInstanceLocation());
            if (secretPaths.contains(path)) {
                continue; // already reported with a clearer message
            }
            if ("oneOf".equals(error.getKeyword()) && reported.stream().anyMatch(r -> isBelow(r, path))) {
                continue; // a more specific error below this path explains it
            }
            problems.add((path.isEmpty() ? "<root>" : path) + ": " + describe(error));
        }
        if (!problems.isEmpty()) {
            throw new InventoryException(source, new ArrayList<>(problems));
        }

        Inventory inventory;
        try {
            inventory = mapper.treeToValue(tree, Inventory.class);
        } catch (JacksonException e) {
            throw new InventoryException(source, List.of("cannot bind inventory: " + e.getOriginalMessage()));
        }
        List<String> semantic = checkReferences(inventory);
        if (!semantic.isEmpty()) {
            throw new InventoryException(source, semantic);
        }
        return inventory;
    }

    private static void findPlainSecrets(JsonNode node, String path, Set<String> problems, Set<String> secretPaths) {
        if (node.isObject()) {
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                String childPath = path.isEmpty() ? field.getKey() : path + "." + field.getKey();
                JsonNode value = field.getValue();
                if (SECRET_FIELDS.contains(field.getKey()) && !(value.isString() && SecretRef.isReference(value.asString()))) {
                    problems.add(childPath + ": must be a secret reference like ${ENV_VAR}; plain-text secrets are not allowed");
                    secretPaths.add(childPath);
                } else {
                    findPlainSecrets(value, childPath, problems, secretPaths);
                }
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                findPlainSecrets(node.get(i), path + "[" + i + "]", problems, secretPaths);
            }
        }
    }

    private static boolean isBelow(String candidate, String parent) {
        return parent.isEmpty() ? !candidate.isEmpty()
                : candidate.startsWith(parent + ".") || candidate.startsWith(parent + "[");
    }

    static String format(NodePath nodePath) {
        if (nodePath == null) {
            return "";
        }
        var sb = new StringBuilder();
        for (int i = 0; i < nodePath.getNameCount(); i++) {
            Object element = nodePath.getElement(i);
            if (element instanceof Number) {
                sb.append('[').append(element).append(']');
            } else {
                if (!sb.isEmpty()) {
                    sb.append('.');
                }
                sb.append(element);
            }
        }
        return sb.toString();
    }

    /** The validator's message without its location prefix. Messages describe the expectation, not the value. */
    private static String describe(Error error) {
        String message = error.getMessage();
        int colon = message.indexOf(": ");
        if (colon > 0 && message.startsWith("$")) {
            message = message.substring(colon + 2);
        }
        return message;
    }

    private static List<String> checkReferences(Inventory inventory) {
        List<String> problems = new ArrayList<>();
        Set<String> siteIds = new HashSet<>();
        for (int i = 0; i < inventory.sites().size(); i++) {
            if (!siteIds.add(inventory.sites().get(i).id())) {
                problems.add("sites[" + i + "].id: duplicate site id '" + inventory.sites().get(i).id() + "'");
            }
        }
        for (int i = 0; i < inventory.nas().size(); i++) {
            String site = inventory.nas().get(i).site();
            if (!siteIds.contains(site)) {
                problems.add("nas[" + i + "].site: unknown site '" + site + "', expected one of " + siteIds);
            }
        }
        for (int i = 0; i < inventory.pcs().size(); i++) {
            for (String site : inventory.pcs().get(i).sites()) {
                if (!siteIds.contains(site)) {
                    problems.add("pcs[" + i + "].sites: unknown site '" + site + "', expected one of " + siteIds);
                }
            }
        }
        Set<String> domains = new HashSet<>();
        for (int i = 0; i < inventory.websites().size(); i++) {
            if (!domains.add(inventory.websites().get(i).domain())) {
                problems.add("websites[" + i + "].domain: duplicate domain '" + inventory.websites().get(i).domain() + "'");
            }
        }
        return problems;
    }
}
