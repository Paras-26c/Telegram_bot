package com.example.telegram.controller;

import com.example.telegram.service.TelegramService;
import com.example.telegram.service.TelegramService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/telegram")
@RequiredArgsConstructor
public class TelegramWebhookController {

    private final TelegramService telegramService;

    @PostMapping("/webhook")
    public void receiveUpdate(@RequestBody Map<String,Object> update){

        telegramService.receiveUpdate(update);


    }
}