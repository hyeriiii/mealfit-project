package kr.ac.cnu.campusmeal.nutrition;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class FoodApiConfiguration {
    @Bean
    FoodNutritionClient foodNutritionClient(RestClient.Builder builder, @Value("${FOOD_API_KEY:}") String apiKey) {
        var httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(10));
        return new FoodNutritionClient(builder.requestFactory(factory).build(), apiKey);
    }
}
