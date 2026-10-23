package com.cabinet.medical;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

// UserDetailsServiceAutoConfiguration est exclue : l'authentification passe uniquement
// par JWT, il n'y a pas d'utilisateur en mémoire ni de mot de passe généré au démarrage.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class CabinetMedicalBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(CabinetMedicalBackendApplication.class, args);
	}

}
