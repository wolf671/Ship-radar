package com.shipradar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.shipradar.stream.api.Alert;
import com.shipradar.stream.api.VesselUpdate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.yaml.snakeyaml.Yaml;

/**
 * Compares contracts/backend-api.yaml with /v3/api-docs: paths, parameters with their limits, and response fields.
 * Texts, null rules and error responses are not compared, because springdoc does not know them.
 */
@DatabaseTest
class ContractTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void contractMatchesTheApi() throws Exception {
        Map<String, Object> contract = new Yaml().load(Files.readString(Path.of("../contracts/backend-api.yaml")));
        // JSON is valid YAML
        Map<String, Object> api = new Yaml().load(
                mvc.perform(get("/v3/api-docs")).andReturn().getResponse().getContentAsString());

        assertThat(new Shape(api).operations()).isEqualTo(new Shape(contract).operations());
    }

    /** The stream events are not part of the generated description. */
    @Test
    void streamEventsHaveTheFieldsOfTheContract() throws Exception {
        Map<String, Object> contract = new Yaml().load(Files.readString(Path.of("../contracts/backend-api.yaml")));
        for (Class<?> event : List.of(VesselUpdate.class, Alert.class)) {
            Map<String, Object> schema = Shape.map(Shape.map(Shape.map(contract, "components"), "schemas"),
                    event.getSimpleName());
            assertThat(Arrays.stream(event.getRecordComponents()).map(c -> c.getName()))
                    .containsExactlyInAnyOrderElementsOf(Shape.map(schema, "properties").keySet());
        }
    }

    /** Reduces an OpenAPI document to what both sides describe in the same way. */
    private record Shape(Map<String, Object> document) {

        Map<String, Object> operations() {
            Map<String, Object> result = new TreeMap<>();
            map(document, "paths").forEach((path, item) -> {
                if (!planned(item)) {
                    asMap(item).forEach((method, operation) ->
                            result.put(method + " " + path, operation(asMap(operation))));
                }
            });
            return result;
        }

        private Object operation(Map<String, Object> operation) {
            Map<String, Object> result = new TreeMap<>();
            if (operation.get("parameters") instanceof List<?> parameters) {
                for (Object parameter : parameters) {
                    Map<String, Object> p = resolve(parameter);
                    Map<String, Object> schema = resolve(p.get("schema"));
                    Map<String, Object> limits = new TreeMap<>(Map.of("type", schema(schema)));
                    for (String key : List.of("minimum", "maximum", "default", "pattern")) {
                        if (schema.get(key) != null) {
                            limits.put(key, schema.get(key).toString());
                        }
                    }
                    result.put(p.get("in") + " " + p.get("name"), limits);
                }
            }
            map(map(map(operation, "responses"), "200"), "content").forEach((type, content) ->
                    result.put(type, type.equals("text/event-stream") ? "stream" : schema(map(asMap(content), "schema"))));
            return result;
        }

        private Object schema(Object value) {
            Map<String, Object> schema = resolve(value);
            if (schema.get("oneOf") instanceof List<?> options) {
                return schema(options.stream().filter(o -> !"null".equals(asMap(o).get("type"))).findFirst().orElseThrow());
            }
            Map<String, Object> fields = new TreeMap<>();
            if (schema.get("allOf") instanceof List<?> parts) {
                parts.forEach(part -> fields.putAll(asMap(schema(part))));
            }
            map(schema, "properties").forEach((name, property) -> {
                if (!planned(property)) {
                    fields.put(name, schema(property));
                }
            });
            if (!fields.isEmpty()) {
                return fields;
            }
            if (schema.get("enum") instanceof List<?> values) {
                return new TreeSet<>(values);
            }
            if (schema.get("items") != null) {
                return List.of(schema(schema.get("items")));
            }
            if (schema.get("additionalProperties") instanceof Map<?, ?> values) {
                return Map.of("*", schema(values));
            }
            Object type = schema.get("type");
            List<?> types = type instanceof List<?> list ? list : type == null ? List.of() : List.of(type);
            List<?> values = types.stream().filter(t -> !"null".equals(t)).toList();
            // Several types, or none in the generated description of a Java Object
            return values.size() == 1 ? values.getFirst() : "any";
        }

        private Map<String, Object> resolve(Object value) {
            Map<String, Object> node = asMap(value);
            if (!(node.get("$ref") instanceof String ref)) {
                return node;
            }
            Map<String, Object> target = document;
            for (String key : ref.substring("#/".length()).split("/")) {
                target = map(target, key);
            }
            return resolve(target);
        }

        private static boolean planned(Object node) {
            return Boolean.TRUE.equals(asMap(node).get("x-planned"));
        }

        static Map<String, Object> map(Map<String, Object> node, String key) {
            return node.get(key) == null ? Map.of() : asMap(node.get(key));
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> asMap(Object value) {
            return (Map<String, Object>) value;
        }
    }
}
