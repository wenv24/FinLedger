package com.finledger;

import com.finledger.domain.Account;
import com.finledger.domain.Role;
import com.finledger.domain.User;
import com.finledger.dto.TransferRequest;
import com.finledger.repository.AccountRepository;
import com.finledger.repository.TransactionRepository;
import com.finledger.repository.UserRepository;
import com.finledger.service.BankingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class TransferConcurrencyTest {

    @Autowired
    private BankingService bankingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void concurrentTransfersKeepBalancesConsistent() throws Exception {
        User alice = userRepository.save(new User(
                "concurrent-alice-" + UUID.randomUUID() + "@finledger.test",
                passwordEncoder.encode("Password123!"),
                "Concurrent Alice",
                Role.USER
        ));
        User bob = userRepository.save(new User(
                "concurrent-bob-" + UUID.randomUUID() + "@finledger.test",
                passwordEncoder.encode("Password123!"),
                "Concurrent Bob",
                Role.USER
        ));

        String aliceAccountNumber = "FL" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        String bobAccountNumber = "FL" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);

        Account aliceAccount = new Account(aliceAccountNumber, alice.getId(), "CNY");
        aliceAccount.setBalance(new BigDecimal("1000.0000"));
        accountRepository.save(aliceAccount);

        Account bobAccount = new Account(bobAccountNumber, bob.getId(), "CNY");
        bobAccount.setBalance(new BigDecimal("0.0000"));
        accountRepository.save(bobAccount);

        int taskCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(taskCount);
        CountDownLatch ready = new CountDownLatch(taskCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < taskCount; i++) {
            final int index = i;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                bankingService.transfer(
                        alice.getId(),
                        new TransferRequest(
                                aliceAccountNumber,
                                bobAccountNumber,
                                new BigDecimal("10.00"),
                                "Concurrent transfer " + index
                        ),
                        "concurrent-transfer-" + index + "-" + UUID.randomUUID()
                );
                return null;
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        Account refreshedAlice = accountRepository.findByAccountNumber(aliceAccountNumber).orElseThrow();
        Account refreshedBob = accountRepository.findByAccountNumber(bobAccountNumber).orElseThrow();

        assertThat(refreshedAlice.getBalance()).isEqualByComparingTo("920.0000");
        assertThat(refreshedBob.getBalance()).isEqualByComparingTo("80.0000");
        assertThat(transactionRepository.count()).isGreaterThanOrEqualTo(taskCount);
    }
}
