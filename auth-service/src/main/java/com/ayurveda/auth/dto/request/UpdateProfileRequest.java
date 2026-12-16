package com.ayurveda.auth.dto.request;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateProfileRequest {

    @Size(max = 100)
    private String fullName;

    /** Optional primary-contact photo URL after file-upload-service; stored on tenant. */
    @Size(max = 7_000_000)
    private String photoUrl;

}
