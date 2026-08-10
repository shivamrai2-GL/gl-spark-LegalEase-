package com.legalease.userservice.service.impl;

import com.legalease.userservice.dto.AuthResponseDto;
import com.legalease.userservice.dto.ChangePasswordDto;
import com.legalease.userservice.dto.LoginDto;
import com.legalease.userservice.dto.RegisterDto;
import com.legalease.userservice.dto.UpdateProfileDto;
import com.legalease.userservice.dto.UserDto;
import com.legalease.userservice.entity.Role;
import com.legalease.userservice.entity.User;
import com.legalease.userservice.repository.UserRepository;
import com.legalease.userservice.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @InjectMocks
    private UserServiceImpl userService;

    private User user(UUID id, String name, String email, Role role, boolean active, boolean deleted) {
        User u = new User();
        u.setId(id);
        u.setName(name);
        u.setEmail(email);
        u.setPassword("encoded-password");
        u.setRole(role);
        u.setActive(active);
        u.setDeleted(deleted);
        return u;
    }

    @Test
    void registerUser_createsAndReturnsUser() {
        RegisterDto dto = new RegisterDto("John Doe", "john@legalease.com", "secret123", Role.POLICE_OFFICER);
        User saved = user(UUID.randomUUID(), "John Doe", "john@legalease.com", Role.POLICE_OFFICER, true, false);

        when(userRepository.findByEmail("john@legalease.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenReturn(saved);

        UserDto result = userService.registerUser(dto);

        assertEquals(saved.getId(), result.getId());
        assertEquals("John Doe", result.getName());
        assertEquals("john@legalease.com", result.getEmail());
        assertEquals(Role.POLICE_OFFICER, result.getRole());
        assertTrue(result.isActive());
        verify(passwordEncoder).encode("secret123");
        verify(userRepository).save(any(User.class));
    }

    @Test
    void registerUser_duplicateEmail_throws() {
        RegisterDto dto = new RegisterDto("John Doe", "john@legalease.com", "secret123", Role.POLICE_OFFICER);

        when(userRepository.findByEmail("john@legalease.com"))
                .thenReturn(Optional.of(user(UUID.randomUUID(), "Existing", "john@legalease.com", Role.ADMIN, true, false)));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> userService.registerUser(dto));
        assertEquals("User already exists", ex.getMessage());
        verify(userRepository, org.mockito.Mockito.never()).save(any(User.class));
    }

    @Test
    void registerUser_missingRole_throws() {
        RegisterDto dto = new RegisterDto("John Doe", "john@legalease.com", "secret123", null);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> userService.registerUser(dto));
        assertEquals("Name, email, password and role are required", ex.getMessage());
    }

    @Test
    void registerUser_blankPassword_throws() {
        RegisterDto dto = new RegisterDto("John Doe", "john@legalease.com", "  ", Role.POLICE_OFFICER);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> userService.registerUser(dto));
        assertEquals("Name, email, password and role are required", ex.getMessage());
    }

    @Test
    void login_success_returnsToken() {
        UUID id = UUID.randomUUID();
        User u = user(id, "John Doe", "john@legalease.com", Role.ADMIN, true, false);
        u.setPassword("hashed");

        when(userRepository.findByEmail("john@legalease.com")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);
        when(jwtTokenProvider.generateToken(u)).thenReturn("jwt-token");

        AuthResponseDto result = userService.login(new LoginDto("john@legalease.com", "secret123"));

        assertEquals("jwt-token", result.getToken());
        assertEquals(id, result.getUserId());
        assertEquals(Role.ADMIN, result.getRole());
    }

    @Test
    void login_unknownUser_throws() {
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.login(new LoginDto("nobody@legalease.com", "secret123")));
        assertEquals("Invalid credentials", ex.getMessage());
    }

    @Test
    void login_wrongPassword_throws() {
        User u = user(UUID.randomUUID(), "John Doe", "john@legalease.com", Role.ADMIN, true, false);
        u.setPassword("hashed");

        when(userRepository.findByEmail("john@legalease.com")).thenReturn(Optional.of(u));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.login(new LoginDto("john@legalease.com", "wrong")));
        assertEquals("Invalid credentials", ex.getMessage());
    }

    @Test
    void login_deletedAccount_throws() {
        User u = user(UUID.randomUUID(), "John Doe", "john@legalease.com", Role.ADMIN, true, true);

        when(userRepository.findByEmail("john@legalease.com")).thenReturn(Optional.of(u));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.login(new LoginDto("john@legalease.com", "secret123")));
        assertEquals("Account is deactivated. Contact your administrator.", ex.getMessage());
    }

    @Test
    void getUserById_success() {
        UUID id = UUID.randomUUID();
        User u = user(id, "John Doe", "john@legalease.com", Role.LAWYER, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(u));

        UserDto result = userService.getUserById(id);

        assertEquals(id, result.getId());
        assertEquals("John Doe", result.getName());
    }

    @Test
    void getUserById_deletedUser_throws() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id))
                .thenReturn(Optional.of(user(id, "John Doe", "john@legalease.com", Role.LAWYER, false, true)));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> userService.getUserById(id));
        assertEquals("User not found", ex.getMessage());
    }

    @Test
    void getAllUsers_returnsOnlyNonDeleted() {
        User a = user(UUID.randomUUID(), "Alice", "alice@legalease.com", Role.POLICE_OFFICER, true, false);
        User b = user(UUID.randomUUID(), "Bob", "bob@legalease.com", Role.INVESTIGATOR, true, false);

        when(userRepository.findByIsDeletedFalse()).thenReturn(List.of(a, b));

        List<UserDto> result = userService.getAllUsers();

        assertEquals(2, result.size());
        assertEquals("Alice", result.get(0).getName());
    }

    @Test
    void updateProfile_updatesNameAndEmail() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "Old Name", "old@legalease.com", Role.ADMIN, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(userRepository.findByEmail("new@legalease.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateProfile(id, new UpdateProfileDto("New Name", "new@legalease.com"));

        assertEquals("New Name", result.getName());
        assertEquals("new@legalease.com", result.getEmail());
        verify(userRepository).save(existing);
    }

    @Test
    void updateProfile_emailAlreadyInUse_throws() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "Alice", "alice@legalease.com", Role.ADMIN, true, false);
        User other = user(UUID.randomUUID(), "Bob", "bob@legalease.com", Role.LAWYER, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(userRepository.findByEmail("bob@legalease.com")).thenReturn(Optional.of(other));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.updateProfile(id, new UpdateProfileDto("Alice", "bob@legalease.com")));
        assertEquals("Email already exists", ex.getMessage());
    }

    @Test
    void changePassword_success() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "John", "john@legalease.com", Role.ADMIN, true, false);
        existing.setPassword("encoded-current");

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(passwordEncoder.matches("currentPass", "encoded-current")).thenReturn(true);
        when(passwordEncoder.encode("newPass123")).thenReturn("encoded-new");

        userService.changePassword(id, new ChangePasswordDto("currentPass", "newPass123"));

        assertEquals("encoded-new", existing.getPassword());
        verify(userRepository).save(existing);
    }

    @Test
    void changePassword_tooShort_throws() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "John", "john@legalease.com", Role.ADMIN, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.changePassword(id, new ChangePasswordDto("currentPass", "abc")));
        assertEquals("New password must be at least 6 characters", ex.getMessage());
    }

    @Test
    void changePassword_wrongCurrentPassword_throws() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "John", "john@legalease.com", Role.ADMIN, true, false);
        existing.setPassword("encoded-current");

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(passwordEncoder.matches("wrong", "encoded-current")).thenReturn(false);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> userService.changePassword(id, new ChangePasswordDto("wrong", "newPass123")));
        assertEquals("Current password is incorrect", ex.getMessage());
    }

    @Test
    void updateUserStatus_togglesActiveFlag() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "John", "john@legalease.com", Role.ADMIN, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserDto result = userService.updateUserStatus(id, false);

        assertFalse(result.isActive());
        assertFalse(existing.isActive());
    }

    @Test
    void deleteUser_softDeletes() {
        UUID id = UUID.randomUUID();
        User existing = user(id, "John", "john@legalease.com", Role.ADMIN, true, false);

        when(userRepository.findById(id)).thenReturn(Optional.of(existing));

        userService.deleteUser(id);

        assertTrue(existing.isDeleted());
        assertFalse(existing.isActive());
        verify(userRepository).save(existing);
    }

    @Test
    void findActiveUser_notFound_throws() {
        UUID id = UUID.randomUUID();
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class, () -> userService.deleteUser(id));
        assertNotNull(ex);
    }
}
