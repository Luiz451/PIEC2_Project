package com.sigg.fazendadigital.domain.interface_adapters.api.routes;

import com.sigg.fazendadigital.domain.entities.Usuario;
import com.sigg.fazendadigital.domain.interface_adapters.api.dto.AuthResponse;
import com.sigg.fazendadigital.domain.interface_adapters.api.dto.LoginRequest;
import com.sigg.fazendadigital.domain.interface_adapters.api.dto.RegisterRequest;
import com.sigg.fazendadigital.domain.service.TokenService;
import com.sigg.fazendadigital.infraestructure.persistence.UsuarioRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final UUID FAZENDA_PADRAO_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Set<String> ROLES_PERMITIDAS = Set.of("admin", "fazendeiro", "operador", "veterinario");

    private final AuthenticationManager authenticationManager;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {
        String emailNormalizado = request.email().trim().toLowerCase(Locale.ROOT);

        if (usuarioRepository.existsByEmailIgnoreCase(emailNormalizado)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("mensagem", "Já existe um usuário cadastrado com este e-mail."));
        }

        String roleNormalizada = (request.role() == null || request.role().isBlank())
                ? "operador"
                : request.role().trim().toLowerCase(Locale.ROOT);

        if (!ROLES_PERMITIDAS.contains(roleNormalizada)) {
            return ResponseEntity.badRequest()
                    .body(Map.of("mensagem", "Perfil inválido. Use: admin, fazendeiro, operador ou veterinario."));
        }

        UUID fazendaId = request.fazendaId() != null ? request.fazendaId() : FAZENDA_PADRAO_ID;

        Usuario novoUsuario = Usuario.builder()
                .fazendaId(fazendaId)
                .nome(request.nome().trim())
                .email(emailNormalizado)
                .senhaHash(passwordEncoder.encode(request.senha()))
                .role(roleNormalizada)
                .ativo(true)
                .build();

        Usuario usuarioSalvo = usuarioRepository.save(novoUsuario);
        String token = tokenService.gerarToken(usuarioSalvo);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AuthResponse.from(token, usuarioSalvo));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        String emailNormalizado = request.email().trim().toLowerCase(Locale.ROOT);

        var credenciais = new UsernamePasswordAuthenticationToken(emailNormalizado, request.senha());
        Authentication authentication = authenticationManager.authenticate(credenciais);

        Usuario usuario = (Usuario) authentication.getPrincipal();
        String token = tokenService.gerarToken(usuario);

        return ResponseEntity.ok(AuthResponse.from(token, usuario));
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(@AuthenticationPrincipal Usuario usuario) {
        return ResponseEntity.ok(Map.of(
                "id", usuario.getId(),
                "fazendaId", usuario.getFazendaId(),
                "nome", usuario.getNome(),
                "email", usuario.getEmail(),
                "role", usuario.getRole()
        ));
    }
}