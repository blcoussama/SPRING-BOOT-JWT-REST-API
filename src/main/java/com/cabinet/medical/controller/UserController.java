package com.cabinet.medical.controller;

import com.cabinet.medical.dto.request.CreateUserRequest;
import com.cabinet.medical.dto.request.UpdateUserRequest;
import com.cabinet.medical.dto.response.UserResponse;
import com.cabinet.medical.entity.User;
import com.cabinet.medical.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Gestion des comptes patients et médecins : administrateur uniquement. */
@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** Liste des comptes, éventuellement filtrée : {@code ?role=PATIENT|DOCTOR|ADMIN}. */
    @GetMapping
    public List<UserResponse> getUsers(@RequestParam(name = "role", required = false) User.Role role) {
        return userService.getUsers(role);
    }

    @GetMapping("/{id}")
    public UserResponse getUserById(@PathVariable("id") Long userId) {
        return userService.getUserById(userId);
    }

    @PostMapping("/patient")
    public ResponseEntity<UserResponse> createPatient(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createPatient(request));
    }

    @PostMapping("/doctor")
    public ResponseEntity<UserResponse> createDoctor(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createDoctor(request));
    }

    @PutMapping("/{id}")
    public UserResponse updateUser(@PathVariable("id") Long userId, @Valid @RequestBody UpdateUserRequest request) {
        return userService.updateUser(userId, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable("id") Long userId) {
        userService.deleteUser(userId);
        return ResponseEntity.noContent().build();
    }
}
