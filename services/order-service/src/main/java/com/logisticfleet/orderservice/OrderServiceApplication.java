package com.logisticfleet.orderservice;

import com.logisticfleet.orderservice.eta.EtaProperties;
import com.logisticfleet.orderservice.pricing.PricingProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({PricingProperties.class, EtaProperties.class})
public class OrderServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(OrderServiceApplication.class, args);
	}

}
