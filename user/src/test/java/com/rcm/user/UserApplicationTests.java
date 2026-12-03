package com.rcm.user;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "rcm.access.data-file=target/test-data/context-access-store.json")
class UserApplicationTests {

	@Test
	void contextLoads() {
	}

}
