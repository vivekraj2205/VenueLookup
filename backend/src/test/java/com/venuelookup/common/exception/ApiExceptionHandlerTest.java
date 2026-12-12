package com.venuelookup.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

class ApiExceptionHandlerTest {

	@Test
	void convertsMethodSecurityDenialsToForbiddenProblemDetails() {
		var response = new ApiExceptionHandler().handleAccessDenied();
		ProblemDetail problem = response.getBody();

		assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
		assertEquals(HttpStatus.FORBIDDEN.value(), problem.getStatus());
		assertEquals("Forbidden", problem.getTitle());
		assertEquals("You are not allowed to perform this action", problem.getDetail());
		assertEquals(java.util.List.of(), problem.getProperties().get("errors"));
	}
}
