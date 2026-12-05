package com.nexus.config;

import com.nexus.navigation.Algorithm;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Base metadata for the generated OpenAPI contract, plus the response rules springdoc cannot infer
 * from Java records (API.md §2.1, §6.0; IC4):
 * <ul>
 *   <li>every response field is always present (Jackson writes {@code null}s), so all properties of
 *       response schemas are required;</li>
 *   <li>the fields API.md documents as nullable are typed {@code T | null};</li>
 *   <li>algorithm IDs are limited to the {@link Algorithm} values.</li>
 * </ul>
 * Response schemas are those not reachable from any request body. If {@link #NULLABLE_FIELDS} names
 * a schema or field that no longer exists, startup fails, so the contract test catches the drift.
 */
@Configuration
public class OpenApiConfiguration {

    private static final String SCHEMA_REF_PREFIX = "#/components/schemas/";

    /** Response fields that may be {@code null}, by schema name, exactly as listed in API.md §6. */
    static final Map<String, List<String>> NULLABLE_FIELDS = Map.ofEntries(
            Map.entry("BuildingResponse", List.of("description", "address")),
            Map.entry("AdminBuildingResponse", List.of("description", "address")),
            Map.entry("NodeResponse", List.of("name")),
            Map.entry("AdminNodeResponse", List.of("name")),
            Map.entry("EdgeResponse", List.of("label", "blockedReason")),
            Map.entry("AdminEdgeResponse", List.of("label", "blockedReason")),
            Map.entry("LocationResponse", List.of("roomCode", "description")),
            Map.entry("AdminLocationResponse", List.of("roomCode", "description")),
            Map.entry("SearchResultResponse", List.of("roomCode")),
            Map.entry("RouteResponse", List.of("reason", "routeId")),
            Map.entry("InstructionResponse", List.of("targetFloorId")),
            Map.entry("AlgorithmResultResponse", List.of("reason")),
            Map.entry("BlockedEdge", List.of("reason", "blockedBy")),
            Map.entry("ObstacleResponse", List.of("edgeLabel", "reason", "createdBy", "resolvedAt", "resolvedBy")));

    @Bean
    OpenAPI nexusOpenApi() {
        return new OpenAPI().info(new Info().title("NEXUS API").version("v1"));
    }

    @Bean
    OpenApiCustomizer responseContractCustomizer() {
        return OpenApiConfiguration::applyResponseContract;
    }

    @SuppressWarnings("rawtypes")
    static void applyResponseContract(OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = openApi.getComponents().getSchemas();
        Set<String> requestSchemas = requestSchemaNames(openApi, schemas);

        schemas.forEach((name, schema) -> {
            if (!requestSchemas.contains(name) && schema.getProperties() != null) {
                schema.setRequired(new ArrayList<>(new TreeSet<String>(schema.getProperties().keySet())));
            }
        });

        NULLABLE_FIELDS.forEach((schemaName, fields) -> {
            Schema schema = schemas.get(schemaName);
            if (schema == null || schema.getProperties() == null) {
                throw new IllegalStateException("OpenAPI nullable rule names unknown schema " + schemaName);
            }
            for (String field : fields) {
                Schema property = (Schema) schema.getProperties().get(field);
                if (property == null) {
                    throw new IllegalStateException(
                            "OpenAPI nullable rule names unknown field " + schemaName + "." + field);
                }
                schema.getProperties().put(field, nullable(property));
            }
        });

        Schema algorithmInfo = schemas.get("AlgorithmInfoResponse");
        if (algorithmInfo != null && algorithmInfo.getProperties() != null
                && algorithmInfo.getProperties().get("id") instanceof Schema id) {
            id.setEnum(Arrays.stream(Algorithm.values()).map(Enum::name).toList());
        }
    }

    /** {@code T} becomes {@code T | null}: a {@code null} type for inline schemas, {@code anyOf} for refs. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema nullable(Schema property) {
        if (property.get$ref() != null) {
            return new Schema<>().anyOf(List.of(new Schema<>().$ref(property.get$ref()), nullSchema()));
        }
        Set<String> types = property.getTypes() == null ? new HashSet<>() : new HashSet<>(property.getTypes());
        if (property.getType() != null) {
            types.add(property.getType());
        }
        types.add("null");
        property.setTypes(new TreeSet<>(types));
        if (property.getEnum() != null && !property.getEnum().contains(null)) {
            List<Object> values = new ArrayList<>(property.getEnum());
            values.add(null);
            property.setEnum(values);
        }
        return property;
    }

    @SuppressWarnings("rawtypes")
    private static Schema nullSchema() {
        Schema<Object> schema = new Schema<>();
        schema.addType("null");
        return schema;
    }

    /** Names of schemas reachable from any request body, following refs, items and properties. */
    @SuppressWarnings("rawtypes")
    private static Set<String> requestSchemaNames(OpenAPI openApi, Map<String, Schema> schemas) {
        Deque<Schema> pending = new ArrayDeque<>();
        if (openApi.getPaths() != null) {
            openApi.getPaths().values().stream()
                    .flatMap(path -> path.readOperations().stream())
                    .map(Operation::getRequestBody)
                    .filter(Objects::nonNull)
                    .map(body -> body.getContent())
                    .filter(Objects::nonNull)
                    .map(Content::values)
                    .flatMap(java.util.Collection::stream)
                    .map(MediaType::getSchema)
                    .filter(Objects::nonNull)
                    .forEach(pending::add);
        }
        Set<String> names = new HashSet<>();
        while (!pending.isEmpty()) {
            Schema schema = pending.pop();
            String ref = schema.get$ref();
            if (ref != null && ref.startsWith(SCHEMA_REF_PREFIX)) {
                String name = ref.substring(SCHEMA_REF_PREFIX.length());
                if (names.add(name) && schemas.get(name) != null) {
                    pending.push(schemas.get(name));
                }
                continue;
            }
            if (schema.getItems() != null) {
                pending.push(schema.getItems());
            }
            if (schema.getProperties() != null) {
                schema.getProperties().values().forEach(child -> pending.push((Schema) child));
            }
        }
        return names;
    }
}
