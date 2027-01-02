package com.venuelookup.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@Profile("pilot")
@EnableScheduling
public class PilotSchedulingConfiguration {}
