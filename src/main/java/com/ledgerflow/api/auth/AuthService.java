package com.ledgerflow.api.auth;

import com.ledgerflow.api.common.error.ConflictException;
import com.ledgerflow.api.common.error.UnauthorizedException;
import com.ledgerflow.api.config.AppProperties;
import com.ledgerflow.api.security.JwtService;
import com.ledgerflow.api.user.User;
import com.ledgerflow.api.user.UserRepository;
import com.ledgerflow.api.wallet.TreasuryService;
import com.ledgerflow.api.wallet.Wallet;
import com.ledgerflow.api.wallet.WalletRepository;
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
    private final TreasuryService treasuryService;
    private final BigDecimal initialWalletBalance;

    public AuthService(UserRepository userRepository,
                       WalletRepository walletRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       TreasuryService treasuryService,
                       AppProperties appProperties) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.treasuryService = treasuryService;
        this.initialWalletBalance = appProperties.getWallet().getInitialBalance();
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (TreasuryService.TREASURY_EMAIL.equals(email)) {
            throw new ConflictException("This email address is reserved.");
        }

        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("A user with this email already exists.");
        }

        User user = new User(email, passwordEncoder.encode(request.password()));
        user = userRepository.saveAndFlush(user);

        Wallet wallet = new Wallet(user, new BigDecimal("0.0000"), "USD");
        wallet = walletRepository.saveAndFlush(wallet);
        if (initialWalletBalance.signum() > 0) {
            treasuryService.creditOpeningBalance(wallet.getId(), initialWalletBalance);
        }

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
