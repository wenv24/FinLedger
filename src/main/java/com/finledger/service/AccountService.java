package com.finledger.service;

import com.finledger.domain.Account;
import com.finledger.dto.AccountResponse;
import com.finledger.dto.CreateAccountRequest;
import com.finledger.exception.ForbiddenException;
import com.finledger.exception.NotFoundException;
import com.finledger.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public AccountResponse createAccount(Long userId, CreateAccountRequest request) {
        String currency = request.currency() == null ? "CNY" : request.currency();
        String accountNumber = generateAccountNumber();
        Account account = new Account(accountNumber, userId, currency);
        account.setBalance(BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY));
        return toResponse(accountRepository.save(account));
    }

    public List<AccountResponse> listAccounts(Long userId) {
        return accountRepository.findByUserIdOrderByIdAsc(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public AccountResponse getAccount(Long userId, String accountNumber) {
        return toResponse(requireOwnedAccount(userId, accountNumber));
    }

    public Account requireOwnedAccount(Long userId, String accountNumber) {
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new NotFoundException("Account not found: " + accountNumber));
        if (!account.getUserId().equals(userId)) {
            throw new ForbiddenException("You do not have access to this account");
        }
        return account;
    }

    public AccountResponse toResponse(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCurrency(),
                account.getStatus().name(),
                account.getUserId(),
                account.getCreatedAt()
        );
    }

    private String generateAccountNumber() {
        for (int attempt = 0; attempt < 10; attempt++) {
            long random = ThreadLocalRandom.current().nextLong(100_000_000_000_000L);
            String number = "FL" + String.format("%014d", random);
            if (!accountRepository.existsByAccountNumber(number)) {
                return number;
            }
        }
        throw new IllegalStateException("Unable to allocate a unique account number");
    }
}
