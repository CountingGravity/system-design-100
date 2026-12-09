package com.sd100.shortener;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@Slf4j
public class Day000UrlShortenerApplication {

	public static void main(String[] args) {
		log.info("Starting URL shortener application: argumentCount={}", args == null ? 0 : args.length);
		SpringApplication.run(Day000UrlShortenerApplication.class, args);
		log.info("URL shortener application started");
	}

}
