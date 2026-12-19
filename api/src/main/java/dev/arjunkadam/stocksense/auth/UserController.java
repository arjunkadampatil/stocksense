package dev.arjunkadam.stocksense.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users")
public class UserController {

  private final UserRepository users;

  public UserController(UserRepository users) {
    this.users = users;
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  @Transactional(readOnly = true)
  @Operation(summary = "All user accounts (ADMIN)")
  public List<AuthController.UserDto> list() {
    return users.findAll(Sort.by("role", "email")).stream().map(AuthController.UserDto::of).toList();
  }
}
