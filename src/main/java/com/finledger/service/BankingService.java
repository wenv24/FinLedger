package com.finledger.service;

import com.finledger.domain.Account;
import com.finledger.domain.AccountStatus;
import com.finledger.domain.LedgerDirection;
import com.finledger.domain.LedgerEntry;
import com.finledger.domain.Transaction;
import com.finledger.domain.TransactionType;
import com.finledger.dto.AmountRequest;
import com.finledger.dto.PageResponse;
import com.finledger.dto.TransactionResponse;
import com.finledger.dto.TransferRequest;
import com.finledger.exception.BadRequestException;
import com.finledger.exception.ConflictException;
import com.finledger.exception.ForbiddenException;
import com.finledger.exception.InsufficientFundsException;
import com.finledger.exception.NotFoundException;
import com.finledger.repository.AccountRepository;
import com.finledger.repository.LedgerEntryRepository;
import com.finledger.repository.TransactionRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class BankingService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AccountService accountService;
    private final TransactionTemplate transactionTemplate;

    public BankingService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            AccountService accountService,
            PlatformTransactionManager transactionManager
    ) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.accountService = accountService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public TransactionResult deposit(
            Long userId,
            String accountNumber,
            AmountRequest request,
            String idempotencyKey
    ) {
        return executeIdempotent(userId, idempotencyKey, () ->
                doDeposit(userId, accountNumber, request, idempotencyKey.trim()));
    }

    public TransactionResult withdraw(
            Long userId,
            String accountNumber,
            AmountRequest request,
            String idempotencyKey
    ) {
        return executeIdempotent(userId, idempotencyKey, () ->
                doWithdraw(userId, accountNumber, request, idempotencyKey.trim()));
    }

    public TransactionResult transfer(
            Long userId,
            TransferRequest request,
            String idempotencyKey
    ) {
        return executeIdempotent(userId, idempotencyKey, () ->
                doTransfer(userId, request, idempotencyKey.trim()));
    }

    public PageResponse<TransactionResponse> history(
            Long userId,
            String accountNumber,
            int page,
            int size,
            TransactionType type,
            LocalDateTime from,
            LocalDateTime to
    ) {
        if (page < 0) {
            throw new BadRequestException("page must be greater than or equal to 0");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("size must be between 1 and 100");
        }

        Account account = accountService.requireOwnedAccount(userId, accountNumber);
        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );

        Specification<Transaction> specification = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(criteriaBuilder.or(
                    criteriaBuilder.equal(root.get("fromAccountId"), account.getId()),
                    criteriaBuilder.equal(root.get("toAccountId"), account.getId())
            ));
            if (type != null) {
                predicates.add(criteriaBuilder.equal(root.get("type"), type));
            }
            if (from != null) {
                predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("createdAt"), to));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };

        Page<Transaction> result = transactionRepository.findAll(specification, pageable);
        return PageResponse.of(result, toResponses(result.getContent()));
    }

    public TransactionResponse toResponse(Transaction transaction) {
        return toResponses(List.of(transaction)).get(0);
    }

    private TransactionResult executeIdempotent(
            Long userId,
            String idempotencyKey,
            Supplier<Transaction> action
    ) {
        String key = requireIdempotencyKey(idempotencyKey);
        Optional<Transaction> existing = transactionRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return new TransactionResult(requireOwnedTransaction(existing.get(), userId), true);
        }

        try {
            Transaction transaction = transactionTemplate.execute(status -> action.get());
            if (transaction == null) {
                throw new IllegalStateException("Transaction was not created");
            }
            return new TransactionResult(transaction, false);
        } catch (DataIntegrityViolationException ex) {
            Transaction replay = transactionRepository.findByIdempotencyKey(key)
                    .orElseThrow(() -> ex);
            return new TransactionResult(requireOwnedTransaction(replay, userId), true);
        }
    }

    private Transaction doDeposit(
            Long userId,
            String accountNumber,
            AmountRequest request,
            String idempotencyKey
    ) {
        Account account = lockAccount(accountNumber);
        requireOwnership(userId, account);
        requireActive(account);
        BigDecimal amount = normalizeAmount(request.amount());

        account.setBalance(account.getBalance().add(amount));
        accountRepository.save(account);

        Transaction transaction = new Transaction(
                newReference(),
                TransactionType.DEPOSIT,
                amount,
                null,
                account.getId(),
                userId,
                idempotencyKey,
                normalizeDescription(request.description())
        );
        transaction = transactionRepository.save(transaction);
        ledgerEntryRepository.save(new LedgerEntry(
                transaction.getId(),
                account.getId(),
                LedgerDirection.CREDIT,
                amount,
                account.getBalance()
        ));
        return transaction;
    }

    private Transaction doWithdraw(
            Long userId,
            String accountNumber,
            AmountRequest request,
            String idempotencyKey
    ) {
        Account account = lockAccount(accountNumber);
        requireOwnership(userId, account);
        requireActive(account);
        BigDecimal amount = normalizeAmount(request.amount());
        if (account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException("Insufficient balance");
        }

        account.setBalance(account.getBalance().subtract(amount));
        accountRepository.save(account);

        Transaction transaction = new Transaction(
                newReference(),
                TransactionType.WITHDRAW,
                amount,
                account.getId(),
                null,
                userId,
                idempotencyKey,
                normalizeDescription(request.description())
        );
        transaction = transactionRepository.save(transaction);
        ledgerEntryRepository.save(new LedgerEntry(
                transaction.getId(),
                account.getId(),
                LedgerDirection.DEBIT,
                amount,
                account.getBalance()
        ));
        return transaction;
    }

    private Transaction doTransfer(
            Long userId,
            TransferRequest request,
            String idempotencyKey
    ) {
        String fromNumber = request.fromAccountNumber();
        String toNumber = request.toAccountNumber();
        if (fromNumber.equals(toNumber)) {
            throw new BadRequestException("fromAccountNumber and toAccountNumber must be different");
        }

        Account from;
        Account to;
        if (fromNumber.compareTo(toNumber) < 0) {
            from = lockAccount(fromNumber);
            to = lockAccount(toNumber);
        } else {
            to = lockAccount(toNumber);
            from = lockAccount(fromNumber);
        }

        requireOwnership(userId, from);
        requireActive(from);
        requireActive(to);
        if (!from.getCurrency().equals(to.getCurrency())) {
            throw new BadRequestException("Accounts must use the same currency");
        }

        BigDecimal amount = normalizeAmount(request.amount());
        if (from.getBalance().compareTo(amount) < 0) {
            throw new InsufficientFundsException("Insufficient balance");
        }

        from.setBalance(from.getBalance().subtract(amount));
        to.setBalance(to.getBalance().add(amount));
        accountRepository.save(from);
        accountRepository.save(to);

        Transaction transaction = new Transaction(
                newReference(),
                TransactionType.TRANSFER,
                amount,
                from.getId(),
                to.getId(),
                userId,
                idempotencyKey,
                normalizeDescription(request.description())
        );
        transaction = transactionRepository.save(transaction);
        ledgerEntryRepository.save(new LedgerEntry(
                transaction.getId(),
                from.getId(),
                LedgerDirection.DEBIT,
                amount,
                from.getBalance()
        ));
        ledgerEntryRepository.save(new LedgerEntry(
                transaction.getId(),
                to.getId(),
                LedgerDirection.CREDIT,
                amount,
                to.getBalance()
        ));
        return transaction;
    }

    private Account lockAccount(String accountNumber) {
        return accountRepository.findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new NotFoundException("Account not found: " + accountNumber));
    }

    private void requireOwnership(Long userId, Account account) {
        if (!account.getUserId().equals(userId)) {
            throw new ForbiddenException("You do not have access to this account");
        }
    }

    private void requireActive(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new BadRequestException("Account is not active");
        }
    }

    private BigDecimal normalizeAmount(BigDecimal amount) {
        return amount.setScale(4, RoundingMode.HALF_UP);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }

    private String requireIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }
        String key = idempotencyKey.trim();
        if (key.length() > 80) {
            throw new BadRequestException("Idempotency-Key must be at most 80 characters");
        }
        return key;
    }

    private Transaction requireOwnedTransaction(Transaction transaction, Long userId) {
        if (!transaction.getInitiatedByUserId().equals(userId)) {
            throw new ConflictException("Idempotency-Key has already been used");
        }
        return transaction;
    }

    private String newReference() {
        return "TX" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 18)
                .toUpperCase(Locale.ROOT);
    }

    private List<TransactionResponse> toResponses(List<Transaction> transactions) {
        Set<Long> accountIds = new HashSet<>();
        for (Transaction transaction : transactions) {
            if (transaction.getFromAccountId() != null) {
                accountIds.add(transaction.getFromAccountId());
            }
            if (transaction.getToAccountId() != null) {
                accountIds.add(transaction.getToAccountId());
            }
        }
        Map<Long, String> accountNumbers = accountRepository.findAllById(accountIds)
                .stream()
                .collect(Collectors.toMap(Account::getId, Account::getAccountNumber));

        return transactions.stream()
                .map(transaction -> new TransactionResponse(
                        transaction.getId(),
                        transaction.getReferenceNo(),
                        transaction.getType().name(),
                        transaction.getStatus().name(),
                        transaction.getAmount(),
                        transaction.getFromAccountId() == null
                                ? null
                                : accountNumbers.get(transaction.getFromAccountId()),
                        transaction.getToAccountId() == null
                                ? null
                                : accountNumbers.get(transaction.getToAccountId()),
                        transaction.getDescription(),
                        transaction.getCreatedAt()
                ))
                .toList();
    }
}
