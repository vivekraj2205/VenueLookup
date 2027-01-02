package com.venuelookup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import com.venuelookup.common.config.PilotStartupChecks;
import com.venuelookup.users.config.AdminBootstrapProperties;
import com.venuelookup.users.config.CorsProperties;
import com.venuelookup.users.config.JwtProperties;

@SpringBootApplication
@EnableConfigurationProperties({ JwtProperties.class, CorsProperties.class, AdminBootstrapProperties.class })
public class VenueLookupApplication {

	public static void main(String[] args) {
		SpringApplication application = new SpringApplication(VenueLookupApplication.class);
		application.addInitializers(context -> PilotStartupChecks.validate(context.getEnvironment()));
		application.run(args);
	}
}
