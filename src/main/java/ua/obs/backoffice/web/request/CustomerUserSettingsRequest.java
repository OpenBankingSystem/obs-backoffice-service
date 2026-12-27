package ua.obs.backoffice.web.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ua.obs.backoffice.web.model.UserSettings;

/** Selected camelCase settings fields only; subject and actor come from the URL and verified context. */
public record CustomerUserSettingsRequest(@NotNull @Positive Long expectedVersion, @NotNull UserSettings settings,
                                          @NotBlank @Size(max = 256) String updateMask) { }
