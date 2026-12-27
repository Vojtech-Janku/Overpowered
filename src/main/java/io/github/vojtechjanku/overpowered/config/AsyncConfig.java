package io.github.vojtechjanku.overpowered.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/** Lets emails go out in the background: a player doesn't wait for the mail server to answer. */
@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfig { }
