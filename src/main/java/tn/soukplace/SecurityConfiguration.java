package tn.soukplace;

import java.util.Locale;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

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
                SELECT email, password_hash, email_verified_at IS NOT NULL AS active
                FROM user_account
                WHERE email = ?
                """, (row, index) -> User.withUsername(row.getString("email"))
                    .password(row.getString("password_hash"))
                    .disabled(!row.getBoolean("active"))
                    .roles("EXPOSANT")
                    .build(), email)
                .stream()
                .findFirst()
                .orElseThrow(() -> new UsernameNotFoundException("Compte introuvable."));
        };
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http
            .authorizeHttpRequests(routes -> routes
                .requestMatchers(
                    "/", "/index.html", "/style.css", "/market.js",
                    "/api/market", "/api/stands", "/actuator/health",
                    "/api/auth/register", "/api/auth/register/csrf",
                    "/activation", "/error"
                ).permitAll()
                .requestMatchers("/exposant").hasRole("EXPOSANT")
                .anyRequest().denyAll())
            .formLogin(login -> login.defaultSuccessUrl("/exposant", true).permitAll())
            .logout(logout -> logout.logoutSuccessUrl("/"))
            .build();
    }
}