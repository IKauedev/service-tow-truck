package com.queuesystem.web;

import com.queuesystem.security.AppUserDetails;
import com.queuesystem.web.Dtos.LoginRequest;
import com.queuesystem.web.Dtos.MeView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Session login for the staff pages. Call {@code GET /api/auth/me} first: it also sets
 * the {@code XSRF-TOKEN} cookie needed by every POST/PUT/DELETE.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contextRepository;
    private final CsrfTokenRepository csrfTokenRepository;

    public AuthController(
            AuthenticationManager authenticationManager,
            SecurityContextRepository contextRepository,
            CsrfTokenRepository csrfTokenRepository) {
        this.authenticationManager = authenticationManager;
        this.contextRepository = contextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @GetMapping("/me")
    public MeView me(Authentication authentication, CsrfToken csrfToken) {
        csrfToken.getToken(); // materializes the deferred token so the cookie is written
        return view(authentication);
    }

    @PostMapping("/login")
    public MeView login(@Valid @RequestBody LoginRequest request, HttpServletRequest http, HttpServletResponse response) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        // New session id after login (session fixation) and a fresh CSRF token.
        http.getSession(true);
        http.changeSessionId();
        csrfTokenRepository.saveToken(null, http, response);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, http, response);
        return view(authentication);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest http, HttpServletResponse response) {
        HttpSession session = http.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        csrfTokenRepository.saveToken(null, http, response);
        return ResponseEntity.noContent().build();
    }

    private static MeView view(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof AppUserDetails user) {
            return new MeView(true, user.username(), user.displayName(), user.role(), user.locations());
        }
        return MeView.anonymous();
    }
}
