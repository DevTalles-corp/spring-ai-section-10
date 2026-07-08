package com.devtalles.medassistant.agent.orchestrator;

public interface OrchestratorService {

    String orchestrate(String symptoms, String model, String userId);
}
