package com.web3.reward;

import com.web3.reward.controller.TokenController;
import com.web3.reward.service.AirdropService;
import com.web3.reward.service.ContractCallService;
import com.web3.reward.service.Erc20Service;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.web3j.abi.TypeEncoder;
import org.web3j.abi.datatypes.Utf8String;
import org.web3j.protocol.ObjectMapperFactory;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.http.HttpService;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TokenControllerTests {

    private static final String REWARD_TOKEN_CONTRACT_ADDRESS = "0x0000000000000000000000000000000000000001";
    private static final String AIRDROP_CONTRACT_ADDRESS = "0x0000000000000000000000000000000000000002";
    private static final String USER_ADDRESS = "0x0000000000000000000000000000000000000003";
    private static final String USER_ADDRESS_WORD = word(BigInteger.valueOf(3));

    private final Map<String, String> rpcResponses = new HashMap<>();
    private final Web3j web3j = Web3j.build(new HttpService() {
        @Override
        protected InputStream performIO(String payload) throws IOException {
            var request = ObjectMapperFactory.getObjectMapper().readTree(payload);
            assertEquals("eth_call", request.path("method").asText());
            var parameters = request.path("params");
            assertEquals("latest", parameters.path(1).asText());
            var transaction = parameters.path(0);
            String key = transaction.path("to").asText() + transaction.path("data").asText();
            String response = rpcResponses.get(key);
            assertNotNull(response, () -> "Unexpected contract call: " + key);
            String json = "{\"jsonrpc\":\"2.0\",\"id\":" + request.path("id").asInt() + "," + response + "}";
            return new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));
        }
    });
    private final ContractCallService contractCallService = new ContractCallService(web3j);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TokenController(
            new Erc20Service(contractCallService, REWARD_TOKEN_CONTRACT_ADDRESS), new AirdropService(contractCallService, AIRDROP_CONTRACT_ADDRESS)
    )).build();

    @AfterEach
    void closeWeb3j() {
        web3j.shutdown();
    }

    @Test
    void readsTokenInfoAndBalanceWithoutLosingPrecision() throws Exception {
        String amount = "9007199254740993123";
        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x06fdde03", word(BigInteger.valueOf(32)) + TypeEncoder.encode(new Utf8String("Reward Token")));
        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x95d89b41", word(BigInteger.valueOf(32)) + TypeEncoder.encode(new Utf8String("RWT")));
        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x313ce567", word(BigInteger.valueOf(6)));
        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x18160ddd", word(new BigInteger(amount)));
        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x70a08231" + USER_ADDRESS_WORD, word(new BigInteger(amount)));

        mockMvc.perform(get("/api/token/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value(REWARD_TOKEN_CONTRACT_ADDRESS))
                .andExpect(jsonPath("$.name").value("Reward Token"))
                .andExpect(jsonPath("$.symbol").value("RWT"))
                .andExpect(jsonPath("$.decimals").value(6))
                .andExpect(jsonPath("$.totalSupplyRaw").value(amount))
                .andExpect(jsonPath("$.totalSupply").value("9007199254740.993123"));

        mockMvc.perform(get("/api/token/balance/{address}", USER_ADDRESS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").value(USER_ADDRESS))
                .andExpect(jsonPath("$.balanceRaw").value(amount))
                .andExpect(jsonPath("$.balance").value("9007199254740.993123"));
    }

    @Test
    void readsUsedAndUnusedNoncesFromAirdrop() throws Exception {
        respond(AIRDROP_CONTRACT_ADDRESS, "0x6a8a6894" + USER_ADDRESS_WORD + word(BigInteger.ZERO), word(BigInteger.ZERO));
        respond(AIRDROP_CONTRACT_ADDRESS, "0x6a8a6894" + USER_ADDRESS_WORD + word(BigInteger.ONE), word(BigInteger.ONE));

        mockMvc.perform(get("/api/token/airdrop/nonces/{address}/{nonce}", USER_ADDRESS, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(false));
        mockMvc.perform(get("/api/token/airdrop/nonces/{address}/{nonce}", USER_ADDRESS, 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonce").value("1"))
                .andExpect(jsonPath("$.used").value(true));
    }

    @Test
    void rejectsInvalidInputsBeforeCallingRpc() throws Exception {
        mockMvc.perform(get("/api/token/balance/{address}", "0x123"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/token/airdrop/nonces/{address}/{nonce}", USER_ADDRESS, -1))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/token/airdrop/nonces/{address}/{nonce}", USER_ADDRESS, BigInteger.ONE.shiftLeft(256)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsBadGatewayForRpcErrorsAndMissingContractData() throws Exception {
        rpcResponses.put(REWARD_TOKEN_CONTRACT_ADDRESS + "0x06fdde03", "\"error\":{\"code\":3,\"message\":\"execution reverted\"}");
        mockMvc.perform(get("/api/token/info")).andExpect(status().isBadGateway());

        respond(REWARD_TOKEN_CONTRACT_ADDRESS, "0x06fdde03", "");
        mockMvc.perform(get("/api/token/info")).andExpect(status().isBadGateway());
    }

    private void respond(String contract, String calldata, String data) {
        rpcResponses.put(contract + calldata, "\"result\":\"0x" + data + "\"");
    }

    private static String word(BigInteger value) {
        return "%064x".formatted(value);
    }
}
