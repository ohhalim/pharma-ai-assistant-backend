package com.pharma.assistant;

import org.springframework.boot.SpringApplication;

public class TestPharmaAiAssistantApplication {

	public static void main(String[] args) {
		SpringApplication.from(PharmaAiAssistantApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
