package com.devtalles.medassistant.agent;

import com.devtalles.medassistant.config.ClientResolver;
import com.devtalles.medassistant.dto.AppointmentInfo;
import com.devtalles.medassistant.dto.agent.AppointmentRequest;
import com.devtalles.medassistant.service.AppointmentService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class AppointmentChainServiceImpl implements AppointmentChainService{

    private final ClientResolver clientResolver;
    private final AppointmentService appointmentService;

    @Value("classpath:prompts/appointment-extraction.st")
    private Resource extractionResource;

    @Value("classpath:prompts/appointment-confirmation.st")
    private Resource confirmationResource;

    private PromptTemplate extractionTemplate;
    private PromptTemplate confirmationTemplate;

    @PostConstruct
    void init(){
        extractionTemplate = new PromptTemplate(extractionResource);
        confirmationTemplate = new PromptTemplate(confirmationResource);
    }

    @Override
    public String bookAppointmentChain(String userRequest, String model, Long userId) {
        AppointmentRequest extrated = interpret(userRequest, model, userId);
        List<AppointmentInfo> available = search(extrated);
        return confirm(userRequest, available, model, userId);
    }


    private AppointmentRequest interpret(String userRequest, String model, Long userId){
        String prompt = extractionTemplate.render(Map.of("pedido", userRequest,
                "fechaActual", LocalDate.now().toString()
                ));

        AppointmentRequest extracted = ChatClient.create(clientResolver.resolveModel(model))
                .prompt()
                .system("Sos un extractor de datos. Extraés exactamente lo que dice el texto, " +
                        "sin interpretar ni cambiar nada.")
                .user(prompt)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(userId)))
                .call()
                .entity(AppointmentRequest.class);

        log.info("Chain paso 1 — extraído: specialty={}, date={}", extracted.specialty(), extracted.date());

        return extracted;
    }

    private List<AppointmentInfo> search(AppointmentRequest extrated){
        List<AppointmentInfo> available = appointmentService.findAvailableAppointments(
                extrated.specialty(), LocalDate.parse(extrated.date())
        );

        log.info("Chain paso 2 — turnos encontrados: {}", available.size());

        return available;
    }

    private String confirm(String userRequest, List<AppointmentInfo> available, String model, Long userId){

        String prompt = confirmationTemplate.render(
                Map.of("pedido", userRequest,
                        "turnos", available.isEmpty() ? "Ninguno disponible. " : available.toString()
                        ));

        log.info("Chain paso 3 — turnos enviados al modelo: {}", available);

        return ChatClient.create(clientResolver.resolveModel(model))
                .prompt()
                .system("Sos un asistente de gestión de turnos médicos. Respondé de forma breve y natural.")
                .user(prompt)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, String.valueOf(userId)))
                .call()
                .content();
    }


}











