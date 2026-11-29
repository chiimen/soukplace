package tn.soukplace;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UserDetailsService users(JdbcTemplate database) {
        return username -> {
            String email = username.strip().toLowerCase(Locale.ROOT);
            return database.query("""
                SELECT email, password_hash, email_verified_at IS NOT NULL AS active,
                       session_version
                FROM user_account
                WHERE email = ?
                """, (row, index) -> new ExhibitorUser(
                    row.getString("email"),
                    row.getString("password_hash"),
                    row.getBoolean("active"),
                    row.getLong("session_version")), email)
                .stream()
                .findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable."));
        };
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, JdbcTemplate database) throws Exception {
        return http
            .authorizeHttpRequests(routes -> routes
                .requestMatchers(
                    "/", "/index.html", "/style.css", "/market.js",
                    "/api/market", "/api/stands", "/actuator/health",
		    "/actuator/prometheus",
                    "/api/auth/register", "/api/auth/register/csrf",
                    "/inscription", "/activation", "/error",
                    "/mot-de-passe-oublie", "/reinitialiser-mot-de-passe"
                ).permitAll()
                .requestMatchers("/exposant").hasRole("EXPOSANT")
                .anyRequest().denyAll())
            .formLogin(login -> login
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .defaultSuccessUrl("/exposant", true)
                .failureUrl("/login?error")
                .permitAll())
            .logout(logout -> logout.logoutSuccessUrl("/"))
            .addFilterBefore(new SessionVersionFilter(database), AuthorizationFilter.class)
            .build();
    }

    private static final class ExhibitorUser extends User {
        private final long sessionVersion;

        ExhibitorUser(String email, String passwordHash, boolean active, long sessionVersion) {
            super(email, passwordHash, active, true, true, true,
                List.of(new SimpleGrantedAuthority("ROLE_EXPOSANT")));
            this.sessionVersion = sessionVersion;
        }
    }

    private static final class SessionVersionFilter extends OncePerRequestFilter {
        private final JdbcTemplate database;
        private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

        SessionVersionFilter(JdbcTemplate database) {
            this.database = database;
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                FilterChain chain) throws ServletException, IOException {
            var authentication = SecurityContextHolder.getContext().getAuthentication();

            if (authentication != null && authentication.getPrincipal() instanceof ExhibitorUser user) {
                Boolean current = database.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM user_account
                        WHERE email = ? AND session_version = ?
                          AND email_verified_at IS NOT NULL
                    )
                    """, Boolean.class, user.getUsername(), user.sessionVersion);

                if (!Boolean.TRUE.equals(current)) {
                    logout.logout(request, response, authentication);
                }
            }

            chain.doFilter(request, response);
        }
    }
}
