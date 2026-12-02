package com.rushgun.wallet.controller;

import com.rushgun.wallet.dto.AuthDtos.AuthResponse;
import com.rushgun.wallet.dto.AuthDtos.LoginRequest;
import com.rushgun.wallet.dto.AuthDtos.RegisterRequest;
import com.rushgun.wallet.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

 private final AuthService service;

 public AuthController(AuthService service) {
  this.service = service;
 }

 @PostMapping("/register")
 public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
  AuthResponse response = service.register(request);
  return ResponseEntity.status(HttpStatus.CREATED).body(response);
 }

 @PostMapping("/login")
 public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
  return ResponseEntity.ok(service.login(request));
 }
}