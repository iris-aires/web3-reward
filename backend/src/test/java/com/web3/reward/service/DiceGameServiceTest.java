package com.web3.reward.service;

import com.web3.reward.repository.InMemoryDiceRoundStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigInteger;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DiceGameServiceTest {

    private static final String ALICE = "0x0000000000000000000000000000000000000001";
    private static final String BOB = "0x0000000000000000000000000000000000000002";

    private final AirdropService airdrop = mock(AirdropService.class);
    private final LocalAirdropVoucherService vouchers = mock(LocalAirdropVoucherService.class);

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    void serverPointDeterminesEligibilityAndReward(int point) throws Exception {
        var game = new DiceGameService(airdrop, vouchers, new InMemoryDiceRoundStore(), () -> point);
        var round = game.roll(ALICE, UUID.randomUUID());

        assertEquals(point, round.point());
        assertEquals(point > 3 ? point : 0, round.rewardRwt());
        assertEquals(round, game.latest(ALICE));

        if (point <= 3) {
            var error = assertThrows(ResponseStatusException.class, () -> game.issue(ALICE, round.id()));
            assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        } else {
            game.issue(ALICE, round.id());
            verify(vouchers).issue(ALICE, point, nonce(round.id()));
        }
    }

    @Test
    void retriesReturnSameRoundAndUnclaimedWinBlocksAnotherRoll() throws Exception {
        var draws = new AtomicInteger();
        var game = new DiceGameService(airdrop, vouchers, new InMemoryDiceRoundStore(), () -> 4 + draws.getAndIncrement());
        var request = UUID.randomUUID();
        var first = game.roll(ALICE, request);

        assertEquals(first, game.roll(ALICE, request));
        assertEquals(first, game.roll(ALICE, UUID.randomUUID()));
        assertEquals(1, draws.get());
        assertThrows(ResponseStatusException.class, () -> game.issue(BOB, first.id()));

        when(airdrop.isNonceUsed(ALICE, nonce(first.id()))).thenReturn(true);
        var next = game.roll(ALICE, UUID.randomUUID());
        assertNotEquals(first.id(), next.id());
        assertEquals(5, next.rewardRwt());
        assertThrows(ResponseStatusException.class, () -> game.issue(ALICE, first.id()));
    }

    @Test
    void retryOfEarlierRequestReturnsItsOriginalRoundWithoutMovingLatest() throws Exception {
        var draws = new AtomicInteger();
        var game = new DiceGameService(airdrop, vouchers, new InMemoryDiceRoundStore(), draws::incrementAndGet);
        UUID firstRequest = UUID.randomUUID();
        var first = game.roll(ALICE, firstRequest);
        var second = game.roll(ALICE, UUID.randomUUID());

        assertEquals(first, game.roll(ALICE, firstRequest));
        assertEquals(second, game.latest(ALICE));
        assertEquals(2, draws.get());
    }

    @Test
    void invalidRoundCannotRequestStandaloneVoucher() {
        var game = new DiceGameService(airdrop, vouchers, new InMemoryDiceRoundStore(), () -> 6);

        assertThrows(ResponseStatusException.class, () -> game.issue(ALICE, UUID.randomUUID()));
        verifyNoInteractions(vouchers);
    }

    private static BigInteger nonce(UUID id) {
        return new BigInteger(id.toString().replace("-", ""), 16).setBit(192);
    }
}
