package org.gms.config;

import org.gms.aop.AuthEntryPointJwt;
import org.springframework.http.HttpMethod;
import org.gms.constants.api.ApiConstant;
import org.gms.aop.AuthTokenFilter;
import org.gms.service.UserDetailsServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity()
public class SpringSecurityConfig {
    private final UserDetailsServiceImpl userDetailsService;
    private final AuthEntryPointJwt unauthorizedHandler;

    @Autowired
    public SpringSecurityConfig(UserDetailsServiceImpl userDetailsService, AuthEntryPointJwt unauthorizedHandler) {
        this.userDetailsService = userDetailsService;
        this.unauthorizedHandler = unauthorizedHandler;
    }

    @Bean
    public AuthTokenFilter authenticationJwtTokenFilter() {
        return new AuthTokenFilter();
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();

        authProvider.setUserDetailsService(userDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder());

        return authProvider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .exceptionHandling((config) -> config.authenticationEntryPoint(unauthorizedHandler))
                .sessionManagement((config) -> config.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests((config) -> config
                        .requestMatchers(HttpMethod.POST, "/auth/v1/login", "/portal/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/portal/v1/public/articles").permitAll()
                        .requestMatchers("/portal/**").hasRole("PORTAL")
                        .requestMatchers("/swagger-ui/**").permitAll()
                        .requestMatchers("/v3/api-docs/**").permitAll()
                        // 允许访问前端web
                        .requestMatchers("/", "/static/**", "/index.html", "/assets/**").permitAll()
                        // 2026-12-07 Boss 图标：静态图标免鉴权（img 标签无法携带 JWT）。
                        // 2026-12-08：/icon 拆分——只读解析/info 免鉴权；写接口 /icon/v1/cache 需登录，
                        // 防恶意脚本 POST force:true 反复打服务端提图/CDN。
                        .requestMatchers("/game-assets/**").permitAll()
                        .requestMatchers("/icon/" + ApiConstant.LATEST + "/resolve/**",
                                "/icon/" + ApiConstant.LATEST + "/info").permitAll()
                        // 启动器公开聚合与补丁静态资源免鉴权（仅开放只读 GET）
                        .requestMatchers(HttpMethod.GET, "/public/launcher/**", "/public/patch/**").permitAll()
                        .anyRequest().hasRole("ADMIN"))
                .authenticationProvider(authenticationProvider())
                .addFilterBefore(authenticationJwtTokenFilter(), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
