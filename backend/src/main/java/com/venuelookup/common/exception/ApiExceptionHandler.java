package com.venuelookup.common.exception;

import java.util.List;

import jakarta.validation.ConstraintViolationException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import com.venuelookup.enquiries.service.EnquiryReviewConflictException;

import com.venuelookup.enquiries.service.EnquiryVenueIneligibleException;
import com.venuelookup.users.service.EmailAlreadyRegisteredException;
import com.venuelookup.users.service.InvalidCredentialsException;
import com.venuelookup.users.service.InvalidRegistrationException;
import com.venuelookup.users.service.InvalidInvitationException;
import com.venuelookup.users.service.LoginThrottledException;
import com.venuelookup.users.service.OwnerProfileNotFoundException;
import com.venuelookup.users.service.UserNotFoundException;
import com.venuelookup.bookings.service.BookingConflictException;
import com.venuelookup.bookings.service.BookingDecisionConflictException;
import com.venuelookup.bookings.service.BookingInputException;
import com.venuelookup.bookings.service.BookingNotFoundException;
import com.venuelookup.venues.service.InvalidVenueSearchException;
import com.venuelookup.venues.service.VenueModerationConflictException;
import com.venuelookup.venues.service.VenueInputException;
import com.venuelookup.venues.service.ReviewedFitConflictException;
import com.venuelookup.venues.service.VenueNotFoundException;
import com.venuelookup.venues.storage.ImageProcessingException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRequest(MethodArgumentNotValidException exception) {
		List<FieldViolation> errors = exception.getBindingResult().getFieldErrors().stream()
				.map(this::toFieldViolation)
				.toList();
		return validationProblem(errors);
	}

	@ExceptionHandler(HandlerMethodValidationException.class)
	public ResponseEntity<ProblemDetail> handleMethodValidation(HandlerMethodValidationException exception) {
		return validationProblem(List.of());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ProblemDetail> handleUnreadableRequest() {
		return validationProblem(List.of());
	}

	@ExceptionHandler(EmailAlreadyRegisteredException.class)
	public ResponseEntity<ProblemDetail> handleDuplicateEmail(EmailAlreadyRegisteredException exception) {
		return problem(HttpStatus.CONFLICT, "Account conflict", exception.getMessage());
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	public ResponseEntity<ProblemDetail> handleInvalidCredentials(InvalidCredentialsException exception) {
		return problem(HttpStatus.UNAUTHORIZED, "Authentication failed", exception.getMessage());
	}

	@ExceptionHandler(LoginThrottledException.class)
	public ResponseEntity<ProblemDetail> handleLoginThrottled(LoginThrottledException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, exception.getMessage());
		problem.setTitle("Too many login attempts");
		problem.setProperty("code", "login_throttled");
		problem.setProperty("errors", List.of());
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.getRetryAfterSeconds()))
				.body(problem);
	}

	@ExceptionHandler(InvalidInvitationException.class)
	public ResponseEntity<ProblemDetail> handleInvalidInvitation(InvalidInvitationException exception) {
		return problem(HttpStatus.FORBIDDEN, "Invitation required", exception.getMessage());
	}

	@ExceptionHandler(com.venuelookup.users.service.InvalidRecoveryException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRecovery() {
		return problem(HttpStatus.FORBIDDEN, "Recovery denied", "A valid current customer recovery code is required.");
	}

	@ExceptionHandler(InvalidRegistrationException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRegistration(InvalidRegistrationException exception) {
		return validationProblem(List.of(new FieldViolation(exception.getField(), "invalid_value", exception.getMessage())));
	}

	@ExceptionHandler(InvalidVenueSearchException.class)
	public ResponseEntity<ProblemDetail> handleInvalidVenueSearch(InvalidVenueSearchException exception) {
		return validationProblem(List.of(new FieldViolation(
				exception.getField(), exception.getCode(), exception.getMessage())));
	}

	@ExceptionHandler(VenueNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleVenueNotFound() {
		return problem(HttpStatus.NOT_FOUND, "Venue not found", "The requested venue does not exist");
	}

	@ExceptionHandler(OwnerProfileNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleOwnerProfileNotFound() {
		return problem(HttpStatus.NOT_FOUND, "Owner profile not found", "The requested owner profile does not exist");
	}

	@ExceptionHandler(UserNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleUserNotFound() {
		return problem(HttpStatus.NOT_FOUND, "User not found", "The requested user does not exist");
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ProblemDetail> handleAccessDenied() {
		return problem(HttpStatus.FORBIDDEN, "Forbidden", "You are not allowed to perform this action");
	}

	@ExceptionHandler(VenueModerationConflictException.class)
	public ResponseEntity<ProblemDetail> handleModerationConflict() {
		return problem(HttpStatus.CONFLICT, "Venue moderation conflict", "The venue cannot transition from its current status");
	}

	@ExceptionHandler(ReviewedFitConflictException.class)
	public ResponseEntity<ProblemDetail> handleReviewedFitConflict(ReviewedFitConflictException ex) {
		return problem(HttpStatus.CONFLICT, "Reviewed facts conflict", ex.getMessage());
	}

	@ExceptionHandler(VenueInputException.class)
	public ResponseEntity<ProblemDetail> handleVenueInput(VenueInputException exception) {
		return validationProblem(List.of(new FieldViolation(
				exception.getField(), exception.getCode(), exception.getMessage())));
	}

	@ExceptionHandler(BookingInputException.class)
	public ResponseEntity<ProblemDetail> handleBookingInput(BookingInputException exception) {
		return validationProblem(List.of(new FieldViolation(
				exception.getField(), exception.getCode(), exception.getMessage())));
	}

	@ExceptionHandler(BookingConflictException.class)
	public ResponseEntity<ProblemDetail> handleBookingConflict(BookingConflictException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Booking conflict");
		problem.setProperty("errors", List.of(new FieldViolation(
				exception.getField(), exception.getCode(), exception.getMessage())));
		return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
	}

	@ExceptionHandler(BookingDecisionConflictException.class)
	public ResponseEntity<ProblemDetail> handleBookingDecisionConflict(BookingDecisionConflictException exception) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
		problem.setTitle("Booking decision conflict");
		problem.setProperty("errors", List.of(new FieldViolation(
				"status", "invalid_transition", exception.getMessage())));
		return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
	}

	@ExceptionHandler(BookingNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleBookingNotFound() {
		return problem(HttpStatus.NOT_FOUND, "Booking not found", "The requested booking does not exist");
	}

	@ExceptionHandler(ImageProcessingException.class)
	public ResponseEntity<ProblemDetail> handleInvalidImage(ImageProcessingException exception) {
		return validationProblem(List.of(new FieldViolation("file", "invalid_image", exception.getMessage())));
	}

	@ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ProblemDetail> handleInvalidParameter(
			org.springframework.web.method.annotation.MethodArgumentTypeMismatchException exception) {
		return validationProblem(List.of(new FieldViolation(
				exception.getName(), "invalid_value", "Invalid value")));
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<ProblemDetail> handleMissingParameter(
			MissingServletRequestParameterException exception) {
		return validationProblem(List.of(new FieldViolation(
				exception.getParameterName(), "required", "A value is required")));
	}

	private FieldViolation toFieldViolation(FieldError fieldError) {
		String message = fieldError.getDefaultMessage();
		String code = fieldError.getCode();
		return new FieldViolation(
				fieldError.getField(),
				code == null ? "invalid_value" : code.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(),
				message == null ? "Invalid value" : message);
	}

	private ResponseEntity<ProblemDetail> validationProblem(List<FieldViolation> errors) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
		problem.setTitle("Validation failed");
		problem.setProperty("errors", errors);
		return ResponseEntity.badRequest().body(problem);
	}

	private ResponseEntity<ProblemDetail> problem(HttpStatus status, String title, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setProperty("errors", List.of());
		return ResponseEntity.status(status).body(problem);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ProblemDetail> handleConstraintViolation(ConstraintViolationException exception) {
		List<FieldViolation> errors = exception.getConstraintViolations().stream()
				.map(violation -> new FieldViolation(
						violation.getPropertyPath().toString(),
						"invalid_value",
						violation.getMessage()))
				.toList();
		return validationProblem(errors);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ProblemDetail> handleDataConflict() {
		return problem(HttpStatus.CONFLICT, "Data conflict", "The request conflicts with existing data");
	}

	@ExceptionHandler(EnquiryVenueIneligibleException.class)
	public ResponseEntity<ProblemDetail> handleEnquiryVenueIneligible(EnquiryVenueIneligibleException exception) {
		return problem(HttpStatus.UNPROCESSABLE_CONTENT, "Venue does not fit enquiry", exception.getMessage());
	}

	@ExceptionHandler(EnquiryReviewConflictException.class)
	public ResponseEntity<ProblemDetail> handleEnquiryReviewConflict(EnquiryReviewConflictException exception) {
		return problem(HttpStatus.CONFLICT, "Enquiry review conflict", exception.getMessage());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ProblemDetail> handleUnexpectedFailure() {
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error", "The request could not be completed");
	}
}
