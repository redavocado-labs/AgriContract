package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.Role;

// q: part of the organisation name, null or blank for none (then role is required). role: null for every role.
public record SearchAccountsQuery(String q, Role role, int page, int size) {
}
