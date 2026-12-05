package com.nexus.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nexus.building.LocationType;
import com.nexus.common.text.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** L2 / L3 bodies (API.md §4.4, §6.4; lengths from DATABASE.md §4.6). */
public final class LocationRequests {

    private LocationRequests() {
    }

    /** Room rectangle in metres: top-left corner and size. */
    public record Rect(
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal x,
            @NotNull @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal y,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal width,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal depth) {
    }

    @Schema(name = "LocationCreateRequest")
    public record Create(
            @NotNull Long floorId,
            @NotNull Long nodeId,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String roomCode,
            @NotNull LocationType type,
            @Size(max = 500) String description,
            @NotNull @Valid Rect rect) {

        public Create {
            name = Text.trim(name);
            roomCode = Text.trimToNull(roomCode);
            description = Text.trimToNull(description);
        }
    }

    @Schema(name = "LocationUpdateRequest")
    public record Update(
            @NotNull Long floorId,
            @NotNull Long nodeId,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String roomCode,
            @NotNull LocationType type,
            @Size(max = 500) String description,
            @NotNull @Valid Rect rect,
            @NotNull Long version) {

        public Update {
            name = Text.trim(name);
            roomCode = Text.trimToNull(roomCode);
            description = Text.trimToNull(description);
        }

        public Create values() {
            return new Create(floorId, nodeId, name, roomCode, type, description, rect);
        }
    }
}
