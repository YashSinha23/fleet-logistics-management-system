package com.logisticfleet.authservice.auth;

import com.logisticfleet.authservice.user.Role;

import java.util.UUID;

public record RegisterResponse(UUID id, String email, Role role) {
}