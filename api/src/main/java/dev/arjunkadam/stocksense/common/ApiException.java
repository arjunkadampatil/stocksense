package dev.arjunkadam.stocksense.common;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** A failure the client can act on; rendered as RFC 7807 problem+json by {@link GlobalExceptionHandler}. */
public class ApiException extends RuntimeException {

  private final HttpStatus status;
  private final String code;
  private final Map<String, Object> properties = new LinkedHashMap<>();

  public ApiException(HttpStatus status, String code, String message) {
    super(message);
    this.status = status;
    this.code = code;
  }

  public static ApiException notFound(String entity, Object id) {
    return new ApiException(HttpStatus.NOT_FOUND, "not_found", entity + " " + id + " was not found");
  }

  public static ApiException conflict(String code, String message) {
    return new ApiException(HttpStatus.CONFLICT, code, message);
  }

  public static ApiException badRequest(String code, String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, code, message);
  }

  public ApiException with(String key, Object value) {
    properties.put(key, value);
    return this;
  }

  public HttpStatus getStatus() {
    return status;
  }

  public String getCode() {
    return code;
  }

  public Map<String, Object> getProperties() {
    return properties;
  }
}
