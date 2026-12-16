package com.finledger.web;

import com.finledger.domain.TransactionType;
import com.finledger.dto.AccountResponse;
import com.finledger.dto.AmountRequest;
import com.finledger.dto.CreateAccountRequest;
import com.finledger.dto.PageResponse;
import com.finledger.dto.TransactionResponse;
import com.finledger.service.AccountService;
import com.finledger.service.BankingService;
import com.finledger.service.CurrentUserService;
import com.finledger.service.TransactionResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/accounts")
@Tag(name = "Accounts")
@SecurityRequirement(name = "bearerAuth")
public class AccountController {

    private final AccountService accountService;
    private final BankingService bankingService;
    private final CurrentUserService currentUserService;

    public AccountController(
            AccountService accountService,
            BankingService bankingService,
            CurrentUserService currentUserService
    ) {
        this.accountService = accountService;
        this.bankingService = bankingService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    @Operation(summary = "List the current user's accounts")
    public ResponseEntity<List<AccountResponse>> listAccounts() {
        Long userId = currentUserService.requireCurrentUserId();
        return ResponseEntity.ok(accountService.listAccounts(userId));
    }

    @PostMapping
    @Operation(summary = "Open a new account")
    public ResponseEntity<AccountResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request
    ) {
        Long userId = currentUserService.requireCurrentUserId();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(accountService.createAccount(userId, request));
    }

    @GetMapping("/{accountNumber}")
    @Operation(summary = "Get account balance and status")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String accountNumber) {
        Long userId = currentUserService.requireCurrentUserId();
        return ResponseEntity.ok(accountService.getAccount(userId, accountNumber));
    }

    @PostMapping("/{accountNumber}/deposit")
    @Operation(summary = "Deposit funds into an account")
    public ResponseEntity<TransactionResponse> deposit(
            @PathVariable String accountNumber,
            @Valid @RequestBody AmountRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        Long userId = currentUserService.requireCurrentUserId();
        TransactionResult result = bankingService.deposit(userId, accountNumber, request, idempotencyKey);
        return transactionResponse(result);
    }

    @PostMapping("/{accountNumber}/withdraw")
    @Operation(summary = "Withdraw funds from an account")
    public ResponseEntity<TransactionResponse> withdraw(
            @PathVariable String accountNumber,
            @Valid @RequestBody AmountRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        Long userId = currentUserService.requireCurrentUserId();
        TransactionResult result = bankingService.withdraw(userId, accountNumber, request, idempotencyKey);
        return transactionResponse(result);
    }

    @GetMapping("/{accountNumber}/transactions")
    @Operation(summary = "List transaction history with optional filters")
    public ResponseEntity<PageResponse<TransactionResponse>> transactions(
            @PathVariable String accountNumber,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to
    ) {
        Long userId = currentUserService.requireCurrentUserId();
        return ResponseEntity.ok(
                bankingService.history(userId, accountNumber, page, size, type, from, to)
        );
    }

    private ResponseEntity<TransactionResponse> transactionResponse(TransactionResult result) {
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(bankingService.toResponse(result.transaction()));
    }
}
