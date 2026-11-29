package com.sigg.fazendadigital.domain.interface_adapters.api.dto;

import com.sigg.fazendadigital.domain.entities.Usuario;

import java.util.UUID;

public record AuthResponse(
        String token,
        String tipo,
        UUID id,
        UUID fazendaId,
        String nome,
        String email,
        String role
) {
    public static AuthResponse from(String token, Usuario usuario) {
        return new AuthResponse(
                token,
                "Bearer",
                usuario.getId(),
                usuario.getFazendaId(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getRole()
        );
    }
}