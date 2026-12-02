package kr.ac.cnu.campusmeal.nutrition;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.server.ResponseStatusException;

@Configuration
class NutritionReviewAccess implements WebMvcConfigurer, HandlerInterceptor {
    private static final String BASE = "/api/tools/campusmeal";
    private final boolean enabled;
    private final String token;

    NutritionReviewAccess(Environment environment, @Value("${CAMPUSMEAL_ADMIN_TOKEN:}") String token) {
        enabled = environment.acceptsProfiles(Profiles.of("nutrition-review-local"));
        this.token = token;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns(BASE + "/admin/nutrition/**", BASE + "/nutrition/search");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        try {
            if (token.length() < 32 || !InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !MessageDigest.isEqual(("Bearer " + token).getBytes(StandardCharsets.UTF_8),
                authorization.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        response.setHeader("Cache-Control", "no-store");
        return true;
    }
}
