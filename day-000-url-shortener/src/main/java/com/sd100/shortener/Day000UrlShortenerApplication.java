package com.sd100.shortener;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class Day000UrlShortenerApplication {

	public static void main(String[] args) {
		SpringApplication.run(Day000UrlShortenerApplication.class, args);
	}

}
