package com.nexus.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nexus.common.text.Text;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** F2 / F3 bodies (API.md §4.4, §6.4). F3 has no {@code buildingId}: floors never change building. */
public final class FloorRequests {

    private FloorRequests() {
    }

    @Schema(name = "FloorCreateRequest")
    public record Create(
            @NotNull Long buildingId,
            @NotNull @Min(-10) @Max(200) Integer level,
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Pattern(regexp = "^[A-Z0-9]{1,3}$", message = "Use 1–3 capital letters or digits.") String shortLabel,
            @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal elevationMeters,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal widthMeters,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal depthMeters) {

        public Create {
            name = Text.trim(name);
            shortLabel = Text.trim(shortLabel);
        }
    }

    @Schema(name = "FloorUpdateRequest")
    public record Update(
            @NotNull @Min(-10) @Max(200) Integer level,
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Pattern(regexp = "^[A-Z0-9]{1,3}$", message = "Use 1–3 capital letters or digits.") String shortLabel,
            @DecimalMin("0.00") @DecimalMax("999999.99") @Digits(integer = 6, fraction = 2) BigDecimal elevationMeters,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal widthMeters,
            @NotNull @DecimalMin(value = "0.00", inclusive = false) @DecimalMax("999999.99")
                    @Digits(integer = 6, fraction = 2) BigDecimal depthMeters,
            @NotNull Long version) {

        public Update {
            name = Text.trim(name);
            shortLabel = Text.trim(shortLabel);
        }
    }
}
