package com.voicethink.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserInfo {
    private String uid;
    private String email;
    private String userName;
    private String externalId;
    public static UserInfo unknown = new UserInfo("", "", "", "");
}
