package com.oryfolks.lms_backend.DTO;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LinkMicrosoftDTO {
    private Long userId;
    private String microsoftOid;
    private String microsoftEmail;
}
