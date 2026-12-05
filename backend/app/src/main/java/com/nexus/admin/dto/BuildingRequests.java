package com.nexus.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.nexus.common.text.Text;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** B2 / B3 bodies (API.md §6.4; lengths from DATABASE.md §4.2). */
public final class BuildingRequests {

    private BuildingRequests() {
    }

    @Schema(name = "BuildingCreateRequest")
    public record Create(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @Size(max = 250) String address) {

        public Create {
            name = Text.trim(name);
            description = Text.trimToNull(description);
            address = Text.trimToNull(address);
        }
    }

    @Schema(name = "BuildingUpdateRequest")
    public record Update(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 500) String description,
            @Size(max = 250) String address,
            @NotNull Long version) {

        public Update {
            name = Text.trim(name);
            description = Text.trimToNull(description);
            address = Text.trimToNull(address);
        }
    }
}
