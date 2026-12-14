package com.ledgerflow.api.auth;

import com.ledgerflow.api.common.error.ConflictException;
import com.ledgerflow.api.common.error.UnauthorizedException;
import com.ledgerflow.api.security.JwtService;
import com.ledgerflow.api.user.User;
import com.ledgerflow.api.user.UserRepository;
import com.ledgerflow.api.wallet.Wallet;
import com.ledgerflow.api.wallet.WalletRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final BigDecimal initialWalletBalance;

    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       @Value("${app.wallet.initial-balance}") BigDecimal initialWalletBalance) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.initialWalletBalance = initialWalletBalance;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("A user with this email already exists.");
        }

        User user = new User(email, passwordEncoder.encode(request.password()));
        user = userRepository.save(user);

        Wallet wallet = new Wallet(user, initialWalletBalance, "USD");
        walletRepository.save(wallet);

        String token = jwtService.generateToken(user.getId(), user.getEmail());
        return AuthResponse.bearer(token, user.getId(), user.getEmail());
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password."));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password.");
        }

        String token = jwtService.generateToken(user.getId(), user.getEmail());
        return AuthResponse.bearer(token, user.getId(), user.getEmail());
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
