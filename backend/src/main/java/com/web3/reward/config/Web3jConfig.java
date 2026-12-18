package com.web3.reward.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.http.HttpService;

@Configuration
public class Web3jConfig {

    @Bean(destroyMethod = "")
    public HttpService web3jRpc(@Value("${web3.anvil-rpc-url}") String anvilRpcUrl) {
        return new HttpService(anvilRpcUrl);
    }

    @Bean(destroyMethod = "shutdown")
    public Web3j web3j(HttpService web3jRpc) {
        return Web3j.build(web3jRpc);
    }
}
