package com.nexus.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nexus.common.text.Text;
import com.nexus.graph.NodeType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** G2 / G3 bodies (API.md §4.4, §6.4). {@code selectable} defaults to true only for entrances. */
public final class NodeRequests {

    private NodeRequests() {
    }

    @Schema(name = "NodeCreateRequest")
    public record Create(
            @NotNull Long floorId,
            @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,40}$",
                    message = "Use 2–40 capital letters, digits or underscores.") String code,
            @Size(max = 120) String name,
            @NotNull NodeType type,
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal x,
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal y,
            Boolean selectable) {

        public Create {
            code = Text.trim(code);
            name = Text.trimToNull(name);
        }
    }

    @Schema(name = "NodeUpdateRequest")
    public record Update(
            @NotNull Long floorId,
            @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,40}$",
                    message = "Use 2–40 capital letters, digits or underscores.") String code,
            @Size(max = 120) String name,
            @NotNull NodeType type,
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal x,
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal y,
            Boolean selectable,
            @NotNull Long version) {

        public Update {
            code = Text.trim(code);
            name = Text.trimToNull(name);
        }

        public Create values() {
            return new Create(floorId, code, name, type, x, y, selectable);
        }
    }
}
