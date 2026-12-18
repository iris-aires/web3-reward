package com.web3.reward;

import com.web3.reward.service.AirdropService;
import com.web3.reward.service.LocalAirdropVoucherService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.methods.response.EthChainId;
import org.web3j.protocol.core.methods.response.EthSign;
import org.web3j.protocol.http.HttpService;

import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LocalAirdropVoucherServiceTest {

    private static final String USER = "0x0000000000000000000000000000000000000001";
    private static final String PROJECT = "0x0000000000000000000000000000000000000002";
    private static final String AIRDROP = "0x0000000000000000000000000000000000000003";
    private static final BigInteger ROUND_NONCE = BigInteger.ONE.shiftLeft(192);

    private final Web3j web3j = mock(Web3j.class);
    private final HttpService rpc = mock(HttpService.class);
    private final AirdropService airdrop = mock(AirdropService.class);

    @Test
    void signsServerCalculatedRewardForRecipientWithRoundNonce() throws IOException {
        allowLocalChain();
        String signature = "0x" + "ab".repeat(65);
        EthSign signed = new EthSign();
        signed.setResult(signature);
        when(rpc.send(any(), eq(EthSign.class))).thenReturn(signed);

        var voucher = issuer("http://127.0.0.1:8545").issue(USER, 4, ROUND_NONCE);

        assertEquals(USER, voucher.recipient());
        assertEquals("4000000000000000000", voucher.amount());
        assertEquals(ROUND_NONCE.toString(), voucher.nonce());
        assertEquals(signature, voucher.signature());

        ArgumentCaptor<Request<?, ?>> request = ArgumentCaptor.captor();
        verify(rpc).send(request.capture(), eq(EthSign.class));
        assertEquals("eth_signTypedData_v4", request.getValue().getMethod());
        assertEquals(PROJECT, request.getValue().getParams().get(0));
        Map<?, ?> data = (Map<?, ?>) request.getValue().getParams().get(1);
        Map<?, ?> domain = (Map<?, ?>) data.get("domain");
        Map<?, ?> message = (Map<?, ?>) data.get("message");
        assertEquals("Claim", data.get("primaryType"));
        assertEquals(AIRDROP, domain.get("verifyingContract"));
        assertEquals(USER, message.get("recipient"));
        assertEquals(voucher.amount(), message.get("amount"));
        assertEquals(voucher.nonce(), message.get("nonce"));
    }

    @Test
    void doesNotSignForWalletThatAlreadyClaimed() throws IOException {
        allowLocalChain();
        when(airdrop.isNonceUsed(USER, ROUND_NONCE)).thenReturn(true);

        var error = assertThrows(ResponseStatusException.class, () -> issuer("http://127.0.0.1:8545").issue(USER, 4, ROUND_NONCE));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(rpc, never()).send(any(), eq(EthSign.class));
    }

    @Test
    void refusesToIssueUsingNonLocalRpc() {
        var error = assertThrows(ResponseStatusException.class, () -> issuer("https://example.com").issue(USER, 4, ROUND_NONCE));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        verifyNoInteractions(web3j, rpc, airdrop);
    }

    private void allowLocalChain() throws IOException {
        doReturn(new Request<>("eth_chainId", List.of(), rpc, EthChainId.class)).when(web3j).ethChainId();
        EthChainId chain = new EthChainId();
        chain.setResult("0x7a69");
        when(rpc.send(any(), eq(EthChainId.class))).thenReturn(chain);
        when(airdrop.projectAddress()).thenReturn(PROJECT);
    }

    private LocalAirdropVoucherService issuer(String rpcUrl) {
        return new LocalAirdropVoucherService(web3j, rpc, airdrop, rpcUrl, PROJECT, AIRDROP, true);
    }
}
