package io.github.vojtechjanku.overpowered.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Session-cookie login for a same-origin frontend: Spring's form login, CSRF on, no JWT.
 *
 * <p>The pages are static files, so they cannot have the CSRF token rendered into them.
 * Instead they fetch it from {@code GET /api/auth/csrf} and send it back as the
 * {@code _csrf} form field (login, logout) or the {@code X-CSRF-TOKEN} header (JSON calls).
 *
 * <p>Every login also sets a remember-me cookie, so a player stays logged in for 30 days: a habit
 * app is opened once or twice a day, and the session alone would end after 30 idle minutes and
 * with every restart of the server.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    private static final Duration STAY_LOGGED_IN = Duration.ofDays(30);

    /** Signs the remember-me cookie; anyone who knows it could forge one, so production sets its own. */
    private final String rememberMeKey;

    SecurityConfig(@Value("${overpowered.remember-me-key}") String rememberMeKey) {
        this.rememberMeKey = rememberMeKey;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login.html", "/register.html", "/css/**", "/js/**", "/img/**").permitAll()
                        // The PWA files: the browser fetches them without a session, and a
                        // redirect to the login page instead would make the app uninstallable.
                        .requestMatchers("/manifest.webmanifest", "/sw.js", "/icons/**", "/favicon.ico").permitAll()
                        // Which Android app is ours (android/README.md): the phone reads it without a login.
                        .requestMatchers("/.well-known/assetlinks.json").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/classes").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/actuator/health", "/error").permitAll()
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/login")
                        .defaultSuccessUrl("/", true)
                        .failureUrl("/login.html?error")
                        .permitAll())
                // Logout clears this cookie as well as the session.
                .rememberMe(remember -> remember
                        .key(rememberMeKey)
                        .alwaysRemember(true)
                        .tokenValiditySeconds((int) STAY_LOGGED_IN.toSeconds()))
                .logout(logout -> logout.logoutSuccessUrl("/login.html?logout"))
                // A browser page that needs a login is redirected to the login page;
                // an API call gets a plain 401 that the JavaScript can react to.
                .exceptionHandling(ex -> ex.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
