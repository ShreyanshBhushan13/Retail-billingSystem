package in.hisabkitab.billingsoftware;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:context-load-test;MODE=MySQL;DB_CLOSE_DELAY=-1",
		"spring.jpa.hibernate.ddl-auto=create-drop",
		"spring.flyway.enabled=false"
})
@ActiveProfiles("dev")
class BillingsoftwareApplicationTests {

	@Test
	void contextLoads() {
	}

}
