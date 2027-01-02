package com.pharma.assistant.collection.client;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClinicalTrialsProperties.class)
class ClinicalTrialsConfiguration {

	@Bean
	ClinicalTrialsClient clinicalTrialsClient(ClinicalTrialsProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		return new ClinicalTrialsClient(RestClient.builder().requestFactory(requestFactory), properties,
				Thread::sleep);
	}

}
