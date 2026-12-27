package ua.obs.backoffice;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import ua.obs.tls.HybridTls;

@SpringBootApplication(excludeName = "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration")
@ConfigurationPropertiesScan
public class BackofficeApplication {
    public static void main(String[] args) {
        HybridTls.require();
        SpringApplication.run(BackofficeApplication.class, args);
    }

    @Bean
    Clock backofficeClock() {
        return Clock.systemUTC();
    }

}
