package com.agricontract.user.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

// Contract MyProfileUpdate: at least one field, no unknown field, and no explicit null (leave the field out instead).
// An empty province or about clears it; phone and address cannot be cleared. A class, not a record: Jackson applies
// Nulls.FAIL to a record's missing fields too.
@Getter
public class UpdateMyProfileRequest {

    private static final String NOT_BLANK = "(?s).*\\S.*";

    @Pattern(regexp = NOT_BLANK)
    @Size(max = 20)
    private String phone;

    @Pattern(regexp = NOT_BLANK)
    @Size(max = 500)
    private String address;

    @Size(max = 100)
    private String province;

    @Size(max = 1000)
    private String about;

    @JsonSetter(nulls = Nulls.FAIL)
    public void setPhone(String phone) {
        this.phone = phone;
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setAddress(String address) {
        this.address = address;
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setProvince(String province) {
        this.province = province;
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setAbout(String about) {
        this.about = about;
    }

    @JsonIgnore
    @AssertTrue(message = "send at least one field")
    public boolean isAnyFieldSent() {
        return phone != null || address != null || province != null || about != null;
    }

    @JsonAnySetter
    void rejectUnknownProperty(String name, Object value) {
        throw new IllegalArgumentException("Unknown property: " + name);
    }
}
