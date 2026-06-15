package com.example.telegram.service;


import org.springframework.stereotype.Service;

@Service
    public class JwtTokenServices {

        private String token;

        public void setToken(String token){
            this.token = token;
        }

        public String getToken(){
            return token;
        }
    }

