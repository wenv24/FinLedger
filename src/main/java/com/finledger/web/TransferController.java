package com.finledger.web;

import com.finledger.dto.TransactionResponse;
import com.finledger.dto.TransferRequest;
import com.finledger.service.BankingService;
import com.finledger.service.CurrentUserService;
import com.finledger.service.TransactionResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transfers")
@Tag(name = "Transfers")
@SecurityRequirement(name = "bearerAuth")
public class TransferController {

    private final BankingService bankingService;
    private final CurrentUserService currentUserService;

    public TransferController(BankingService bankingService, CurrentUserService currentUserService) {
        this.bankingService = bankingService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    @Operation(summary = "Transfer funds between two accounts")
    public ResponseEntity<TransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        Long userId = currentUserService.requireCurrentUserId();
        TransactionResult result = bankingService.transfer(userId, request, idempotencyKey);
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(bankingService.toResponse(result.transaction()));
    }
}
