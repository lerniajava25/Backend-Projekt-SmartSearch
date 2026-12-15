package com.example.smartSearch;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"smartsearch.upload.storage=local",
		"spring.datasource.url=jdbc:h2:mem:smartsearch;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.sql.init.mode=never",
		"spring.jpa.hibernate.ddl-auto=none"
})
class SmartSearchApplicationTests {

	@Test
	void contextLoads() {
	}

}
