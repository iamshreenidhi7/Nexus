package com.nexus.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nexus.common.text.Text;
import com.nexus.routing.model.EdgeType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * E2 / E3 bodies (API.md §6.4). {@code blocked} and {@code available} are not fields here, so
 * sending them is rejected as unknown (use C1–C3).
 */
public final class EdgeRequests {

    private EdgeRequests() {
    }

    @Schema(name = "EdgeCreateRequest")
    public record Create(
            @NotNull Long sourceNodeId,
            @NotNull Long targetNodeId,
            @NotNull EdgeType type,
            @Size(max = 80) String label,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal distanceMeters,
            Boolean bidirectional,
            Boolean accessible) {

        public Create {
            label = Text.trimToNull(label);
        }
    }

    @Schema(name = "EdgeUpdateRequest")
    public record Update(
            @NotNull Long sourceNodeId,
            @NotNull Long targetNodeId,
            @NotNull EdgeType type,
            @Size(max = 80) String label,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal distanceMeters,
            Boolean bidirectional,
            Boolean accessible,
            @NotNull Long version) {

        public Update {
            label = Text.trimToNull(label);
        }

        public Create values() {
            return new Create(sourceNodeId, targetNodeId, type, label, distanceMeters, bidirectional, accessible);
        }
    }
}
