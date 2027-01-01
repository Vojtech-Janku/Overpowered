package io.github.vojtechjanku.overpowered.user;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.authentication.NullRememberMeServices;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.authentication.session.RegisterSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * "Continue with Google", where the server has Google's keys (application-google.yaml). Spring asks
 * Google and checks the answer; what it means is decided here. A player's account logs them in. One
 * that is nobody's waits in the session while its owner registers, or logs in with their password
 * and is connected to it.
 */
@Component
public class GoogleLogin {

    private static final Logger log = LoggerFactory.getLogger(GoogleLogin.class);

    /** In the session: the {@link GoogleAccount} that waits for its player. */
    private static final String WAITING = "google.waiting";
    /** In the session: the id of the player who asked, in the settings, to be connected. */
    private static final String CONNECT = "google.connect";

    /** Spring's word for an answer to no question, or to one that has had its answer. */
    private static final String NOT_ASKED = "authorization_request_not_found";

    private final ObjectProvider<ClientRegistrationRepository> google;
    private final GoogleAccounts accounts;
    private final PlayerRememberMe rememberMe;
    private final SessionRegistry sessions;
    private final SessionAuthenticationStrategy newLogin;
    private final HttpSessionSecurityContextRepository logins = new HttpSessionSecurityContextRepository();

    GoogleLogin(ObjectProvider<ClientRegistrationRepository> google, GoogleAccounts accounts,
                PlayerRememberMe rememberMe, SessionRegistry sessions) {
        this.google = google;
        this.accounts = accounts;
        this.rememberMe = rememberMe;
        this.sessions = sessions;
        // What Spring does to the session at a login with a password.
        this.newLogin = new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new RegisterSessionAuthenticationStrategy(sessions),
                new CsrfAuthenticationStrategy(new HttpSessionCsrfTokenRepository())));
    }

    boolean available() {
        return google.getIfAvailable() != null;
    }

    public void addTo(HttpSecurity http) {
        if (!available()) {
            return;
        }
        http.oauth2Login(login -> login
                .loginPage("/login.html")
                .authorizationEndpoint(to -> to.authorizationRequestResolver(questions()))
                // The signed answer has all we need, so Google isn't asked for anything more.
                .userInfoEndpoint(info -> info.oidcUserService(
                        answer -> new DefaultOidcUser(List.of(), answer.getIdToken())))
                .withObjectPostProcessor(new ObjectPostProcessor<OAuth2LoginAuthenticationFilter>() {
                    /** Google's answer is not a login yet, so it changes nothing by itself. */
                    @Override
                    public <F extends OAuth2LoginAuthenticationFilter> F postProcess(F filter) {
                        filter.setSecurityContextRepository(new NullSecurityContextRepository());
                        filter.setSessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy());
                        filter.setRememberMeServices(new NullRememberMeServices());
                        return filter;
                    }
                })
                .successHandler(this::answered)
                .failureHandler(this::notAnswered));
    }

    /** Spring's own, but only the button in the settings connects: it asks with {@code ?connect}. */
    private OAuth2AuthorizationRequestResolver questions() {
        var usual = new DefaultOAuth2AuthorizationRequestResolver(google.getObject());
        return new OAuth2AuthorizationRequestResolver() {
            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
                OAuth2AuthorizationRequest question = usual.resolve(request);
                if (question != null && !sent(request, "connect")) {
                    take(request, CONNECT);
                }
                return question;
            }

            @Override
            public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registration) {
                return usual.resolve(request, registration);
            }
        };
    }

    private void answered(HttpServletRequest request, HttpServletResponse response, Authentication answer)
            throws IOException {
        GoogleAccount account = GoogleAccount.of((OidcUser) answer.getPrincipal());
        Object connect = take(request, CONNECT);
        if (connect != null && connect.equals(loggedIn(request))) {
            boolean connected = accounts.connect((Long) connect, account);
            response.sendRedirect("/account.html?google=" + (connected ? "connected" : "taken"));
            return;
        }
        Optional<AppUser> player = accounts.playerOf(account);
        if (player.isPresent()) {
            logIn(player.get(), request, response);
            response.sendRedirect("/");
            return;
        }
        request.getSession().setAttribute(WAITING, account);
        response.sendRedirect(accounts.isPlayersEmail(account.email()) ? "/login.html?google" : "/register.html?google");
    }

    private void notAnswered(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        String reason = e instanceof OAuth2AuthenticationException google ? google.getError().getErrorCode() : "";
        if (reason.equals(NOT_ASKED)) {
            // An old page from the browser's history.
            response.sendRedirect("/");
            return;
        }
        String back = take(request, CONNECT) == null ? "/login.html" : "/account.html";
        if (reason.equals(OAuth2ErrorCodes.ACCESS_DENIED)) {
            // The player changed their mind.
            response.sendRedirect(back);
            return;
        }
        log.warn("Login with Google failed", e);
        response.sendRedirect(back + "?google=failed");
    }

    /** The Google account that waits in this session for somebody to register with it. */
    Optional<GoogleAccount> waiting(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return Optional.ofNullable(session).map(s -> (GoogleAccount) s.getAttribute(WAITING));
    }

    /** The player's next question to Google is for connecting. The caller has checked their password. */
    void willConnect(long userId, HttpServletRequest request) {
        request.getSession().setAttribute(CONNECT, userId);
    }

    /**
     * After a login with a password. The login page sends {@code google=connect} if it has told the
     * player that their Google account will be connected.
     */
    public void passwordAccepted(HttpServletRequest request, HttpServletResponse response, Authentication login)
            throws IOException {
        Object waiting = take(request, WAITING);
        if (waiting != null && sent(request, "google")) {
            accounts.connect(((AppUserPrincipal) login.getPrincipal()).id(), (GoogleAccount) waiting);
        }
        response.sendRedirect("/");
    }

    public void passwordRefused(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        response.sendRedirect("/login.html?error" + (sent(request, "google") ? "&google" : ""));
    }

    /** As a login with the password does it: a session that is known to the registry, and the cookie. */
    void logIn(AppUser user, HttpServletRequest request, HttpServletResponse response) {
        take(request, WAITING);
        var player = new AppUserPrincipal(user);
        player.eraseCredentials();
        var login = UsernamePasswordAuthenticationToken.authenticated(player, null, player.getAuthorities());
        newLogin.onAuthentication(login, request, response);
        var context = new SecurityContextImpl(login);
        SecurityContextHolder.setContext(context);
        logins.saveContext(context, request, response);
        rememberMe.loginSuccess(request, response, login);
    }

    /** The id of the player logged in here, or null. Spring looks for ended sessions only after Google's answer. */
    private Long loggedIn(HttpServletRequest request) {
        SessionInformation session = sessions.getSessionInformation(request.getSession().getId());
        if (session == null || session.isExpired()) {
            return null;
        }
        return ((AppUserPrincipal) session.getPrincipal()).id();
    }

    private static boolean sent(HttpServletRequest request, String parameter) {
        return request.getParameterMap().containsKey(parameter);
    }

    private static Object take(HttpServletRequest request, String name) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(name);
        session.removeAttribute(name);
        return value;
    }
}
