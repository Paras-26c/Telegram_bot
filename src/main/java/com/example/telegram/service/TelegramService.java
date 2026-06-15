package com.example.telegram.service;
import com.example.telegram.entity.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import com.example.telegram.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.nio.file.*;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class TelegramService {

    private final UserRepository userRepository;
    private final OtpRepository otpRepository;
    private final SessionRepository sessionRepository;
    private final EmailService emailService;
    private final RestTemplate restTemplate;

    private final String BOT_TOKEN = "";
    @Value("${company.service.url}")
    private String companyServiceUrl;



    private Map<Long,String> userUploadState = new HashMap<>();

    public void receiveUpdate(Map<String,Object> update){

        if(!update.containsKey("message")) return;

        Map<String,Object> message = (Map<String,Object>) update.get("message");

        Long chatId = Long.valueOf(
                ((Map<String,Object>)message.get("chat")).get("id").toString()
        );

        log.info("Incoming message from Chat ID: {}",chatId);

        User user = userRepository.findByChatId(chatId)

                .orElseGet(() -> {
                    User newUser = new User();
                    newUser.setChatId(chatId);
                    return userRepository.save(newUser);
                });


        final Long userId = user.getId();

        String currentMode = userUploadState.get(chatId);

        if(message.containsKey("text")){
            // 🔥 ADD ONLY ONCE (TOP)
            final Long key = user.getClientId() != null ? user.getClientId() : user.getId();

            String text = message.get("text").toString();

            log.info("Text received from {} : {}",chatId,text);

            // ================= START =================
            if(text.equalsIgnoreCase("/start")){

                user.setEmailVerified(false);
                userRepository.save(user);

                // 🔥 CHANGE ONLY INSIDE FILTER (structure same)
                otpRepository.deleteAll(
                        otpRepository.findAll().stream()
                                .filter(o -> o.getClientId() != null &&
                                        o.getClientId().equals(key))   // ✅ FIX
                                .toList()
                );

                sessionRepository.deleteAll(
                        sessionRepository.findAll().stream().filter(s -> s.getClientId() != null &&
                                        s.getClientId().equals(userId))// 🔥 FIX
                                .toList()
                );

                sendMessage(chatId,
                        "Welcome 👋\nEnter your email for verification:");
                return;
            }


            Session session = sessionRepository
                    .findTopByClientIdOrderByIdDesc(key)
                    .orElse(null);
            if(!user.getEmailVerified()){
                session = null;   // 🔥 IGNORE SESSION BEFORE LOGIN
            }

            // ✅ BAN CHECK (same logic)
            if(session != null && session.getBannedUntil()!=null &&
                    LocalDateTime.now().isBefore(session.getBannedUntil())){

                sendMessage(chatId,
                        "🚫 You are banned until: "+session.getBannedUntil());
                return;
            }

            // ✅ SESSION EXPIRY (same logic)
            if(session != null && session.getSessionExpiry()!=null &&
                    LocalDateTime.now().isAfter(session.getSessionExpiry())){

                log.info("Session expired for user {}",chatId);

                user.setEmailVerified(false);
                userRepository.save(user);

                sendMessage(chatId,
                        "⏰ Your session is expired.\nType /start again.");
                return;
            }

            // ================= EMAIL =================
            // 🔥 CHANGE
            //Long key = user.getClientId() != null ? user.getClientId() : user.getId();

            Optional<Otp> latestOtpOpt =
                    otpRepository.findTopByClientIdOrderByIdDesc(key);


            if(!user.getEmailVerified()){

                // 🟢 STEP 1: EMAIL INPUT
                if(text.contains("@")){

                    // purana OTP delete
                    otpRepository .deleteByClientId(key);

                    String otpValue =
                            String.valueOf((int)(Math.random()*900000)+100000);

                    Otp otp = Otp.builder()
                            .otp(otpValue)
                            .otpExpiry(LocalDateTime.now().plusMinutes(1))
                            .otpAttempts(0)
                            .clientId(key)
                            .build();

                    otpRepository.save(otp);
                    otpRepository.flush();

                    System.out.println("🔥 OTP SAVED = " + otpValue);

                    user.setEmail(text);
                    userRepository.save(user);

                    emailService.sendOtp(text, otpValue);

                    sendMessage(chatId,
                            "OTP sent. Enter OTP (valid 1 min):");

                    return;
                }

                // 🟢 STEP 2: OTP VERIFY
                if(latestOtpOpt.isPresent()){

                    Otp latestOtp = latestOtpOpt.get();

                    if(LocalDateTime.now().isAfter(latestOtp.getOtpExpiry())){
                        otpRepository.delete(latestOtp);

                        sendMessage(chatId,
                                "⏰ OTP expired.\nType /start again.");
                        return;
                    }

                    if(text.equals(latestOtp.getOtp())){

                        user.setEmailVerified(true);
                        userRepository.save(user);

                        Map client = getClientByEmail(user.getEmail());

                        Long clientId = Long.valueOf(client.get("id").toString());

                        Map company = (Map) client.get("company");
                        Long companyId = Long.valueOf(company.get("id").toString());

                        user.setClientId(clientId);
                        user.setCompanyId(companyId);
                        userRepository.save(user);
                        userRepository.flush();
                        user = userRepository.findById(user.getId()).orElseThrow();
                        otpRepository.delete(latestOtp);

                        Session newSession = Session.builder()
                                .clientId(clientId)
                                .sessionStart(LocalDateTime.now())
                                .sessionExpiry(LocalDateTime.now().plusMinutes(10))
                                .build();

                        sessionRepository.save(newSession);

                        sendMessage(chatId,"✅ Verification successful!");
                        loginToCompany(user.getEmail());  // 🔥 ADD THIS
                        sendMessage(chatId,
                                "Session expires at: "+newSession.getSessionExpiry());
                        sendMessage(chatId,
                                "Type 'hi' to continue.");

                        return;
                    }

                    // ❌ WRONG OTP
                    int attempts = latestOtp.getOtpAttempts()+1;
                    latestOtp.setOtpAttempts(attempts);

                    if(attempts>=3){

                        Session banSession = Session.builder()
                                .clientId(key)
                                .bannedUntil(LocalDateTime.now().plusHours(1))
                                .build();

                        sessionRepository.save(banSession);

                        otpRepository.delete(latestOtp);

                        sendMessage(chatId,
                                "❌ 3 wrong attempts.\nYou are banned for 1 hour.");
                        return;
                    }

                    otpRepository.save(latestOtp);

                    sendMessage(chatId,
                            "❌ Wrong OTP.\nAttempts left: "+(3-attempts));
                    return;
                }

                // ❌ INVALID INPUT
                sendMessage(chatId,"❌ Please enter valid email first.");
                return;
            }

            // ================= MENU =================
            if("hi".equalsIgnoreCase(text)){

                sendMessage(chatId,
                        "1️⃣ Text\n2️⃣ Image\n3️⃣ Video\n4️⃣ Document\n5️⃣ Exit");
                return;
            }

            switch(text){

                case "1":
                    userUploadState.put(chatId,"TEXT");
                    sendMessage(chatId,"Send TEXT");
                    return;

                case "2":
                    userUploadState.put(chatId,"IMAGE");
                    sendMessage(chatId,"Upload IMAGE");
                    return;

                case "3":
                    userUploadState.put(chatId,"VIDEO");
                    sendMessage(chatId,"Upload VIDEO");
                    return;

                case "4":
                    userUploadState.put(chatId,"DOCUMENT");
                    sendMessage(chatId,"Upload DOCUMENT");
                    return;

                case "5":
                    userUploadState.remove(chatId);
                    sendMessage(chatId,"🙏 Thank you for coming.");
                    return;
            }

            // ================= TEXT UPLOAD =================
            if("TEXT".equals(currentMode)){

                byte[] textBytes=text.getBytes();
                //saveFile(textBytes,"text","txt");
                String fileUrl = saveFile(textBytes,"text","txt");
                Long fileIdDb = saveFileToCompany(fileUrl,"TEXT");
                saveMapping(user,fileIdDb);

                log.info("Text uploaded by {} Size: {}",chatId,textBytes.length);

                sendMessage(chatId,
                        "✅ Text Uploaded Successfully\nSize: "+textBytes.length+" bytes");

                userUploadState.remove(chatId);

                sendMessage(chatId,
                        "Upload another?\n1️⃣ Text\n2️⃣ Image\n3️⃣ Video\n4️⃣ Document\n5️⃣ Exit");

                return;
            }

            if(currentMode!=null && !"TEXT".equals(currentMode)){
                sendMessage(chatId,
                        "❌ Wrong format.\nPlease upload "+currentMode);
                return;
            }
        }

        // ================= IMAGE =================
        if(message.containsKey("photo")){

            if(!"IMAGE".equals(currentMode)){
                sendMessage(chatId,"❌ Wrong format.\nPlease upload "+currentMode);
                return;
            }

            List<Map<String,Object>> photos =
                    (List<Map<String,Object>>)message.get("photo");

            String fileId =
                    photos.get(photos.size()-1).get("file_id").toString();

            //byte[] bytes=downloadFile(fileId);
            //saveFile(bytes,"images","jpg");
            byte[] bytes = downloadFile(fileId);
            String fileUrl = saveFile(bytes,"images","jpg");
            Long fileIdDb = saveFileToCompany(fileUrl,"IMAGE");
            saveMapping(user,fileIdDb);

            log.info("Image uploaded by {} Size: {}",chatId,bytes.length);

            sendMessage(chatId,"✅ Image Uploaded Successfully");

            userUploadState.remove(chatId);

            sendMessage(chatId,
                    "Upload another?\n1️⃣ Text\n2️⃣ Image\n3️⃣ Video\n4️⃣ Document\n5️⃣ Exit");
        }

        // ================= VIDEO =================
        if(message.containsKey("video")){

            if(!"VIDEO".equals(currentMode)){
                sendMessage(chatId,"❌ Wrong format.\nPlease upload "+currentMode);
                return;
            }

            Map<String,Object> video=(Map<String,Object>)message.get("video");

            byte[] bytes=downloadFile(video.get("file_id").toString());

           // saveFile(bytes,"videos","mp4");
            String fileUrl = saveFile(bytes,"videos","mp4");
            Long fileIdDb = saveFileToCompany(fileUrl,"VIDEO");
            saveMapping(user,fileIdDb);

            log.info("Video uploaded by {} Size: {}",chatId,bytes.length);

            sendMessage(chatId,"✅ Video Uploaded Successfully");

            userUploadState.remove(chatId);

            sendMessage(chatId,
                    "Upload another?\n1️⃣ Text\n2️⃣ Image\n3️⃣ Video\n4️⃣ Document\n5️⃣ Exit");
        }

        // ================= DOCUMENT =================
        if(message.containsKey("document")){

            if(!"DOCUMENT".equals(currentMode)){
                sendMessage(chatId,"❌ Wrong format.\nPlease upload "+currentMode);
                return;
            }

            Map<String,Object> doc=(Map<String,Object>)message.get("document");

            byte[] bytes=downloadFile(doc.get("file_id").toString());
           // saveFile(bytes,"documents","pdf");
            String fileUrl = saveFile(bytes,"documents","pdf");
            Long fileIdDb = saveFileToCompany(fileUrl,"DOCUMENT");
            saveMapping(user,fileIdDb);
            log.info("Document uploaded by {} Size: {}",chatId,bytes.length);
            sendMessage(chatId,"✅ Document Uploaded Successfully");
            userUploadState.remove(chatId);
            sendMessage(chatId,
                    "Upload another?\n1️⃣ Text\n2️⃣ Image\n3️⃣ Video\n4️⃣ Document\n5️⃣ Exit");
        }
    }

    private byte[] downloadFile(String fileId){

        String getFileUrl =
                "https://api.telegram.org/bot"+BOT_TOKEN+"/getFile?file_id="+fileId;

        Map response = restTemplate.getForObject(getFileUrl,Map.class);

        Map result=(Map)response.get("result");

        String filePath=result.get("file_path").toString();

        String fileUrl =
                "https://api.telegram.org/file/bot"+BOT_TOKEN+"/"+filePath;

        return restTemplate.getForObject(fileUrl,byte[].class);
    }

    private String saveFile(byte[] fileBytes,String folder,String extension){

        try{

            Path uploadPath=Paths.get("uploads/"+folder);
            Files.createDirectories(uploadPath);

            String fileName =
                    folder+"_"+System.currentTimeMillis()+"."+extension;

            Path path = uploadPath.resolve(fileName);

            Files.write(path,fileBytes);

            // 🔥 URL return
            return "http://localhost:8081/uploads/"+folder+"/"+fileName;

        }catch(IOException e){
            throw new RuntimeException(e);
        }
    }
    @Autowired
    private JwtTokenServices jwtTokenServices;

    private Long saveFileToCompany(String fileUrl, String type){

        String url = companyServiceUrl + "/api/v1/file";

        Map<String,Object> body = new HashMap<>();
        body.put("fileName","file");
        body.put("fileUrl",fileUrl);
        body.put("type",type);

        // 🔥 HEADER ADD
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", jwtTokenServices.getToken());

        HttpEntity<Map<String,Object>> request =
                new HttpEntity<>(body, headers);

        ResponseEntity<Map> response =
                restTemplate.postForEntity(url, request, Map.class);

        Map data = (Map)((Map)response.getBody().get("successResponse")).get("data");

        return Long.valueOf(data.get("id").toString());
    }
    private void saveMapping(User user, Long fileId){

        System.out.println("🔥 CLIENT ID = " + user.getClientId());
        System.out.println("🔥 COMPANY ID = " + user.getCompanyId());
        String url = companyServiceUrl + "/api/v1/file-mapping";
        Long botId = getBotIdByToken();
        System.out.println("🔥 BOT ID = " + botId);

        Map<String,Object> body = new HashMap<>();
        body.put("clientId", user.getClientId());
        body.put("companyId", user.getCompanyId());
        body.put("botId", botId);
        body.put("fileId", fileId);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Authorization", jwtTokenServices.getToken());

        HttpEntity<Map<String,Object>> request =
                new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response =
                    restTemplate.postForEntity(url, request, String.class);

            System.out.println("🔥 MAPPING RESPONSE = " + response.getBody());

        } catch (Exception e) {
            System.out.println("❌ MAPPING FAILED = " + e.getMessage());
        }
    }

    private void sendMessage(Long chatId,String text){

        String url =
                "https://api.telegram.org/bot"+BOT_TOKEN+"/sendMessage";

        Map<String,Object> body =
                Map.of("chat_id",chatId,"text",text);

        restTemplate.postForObject(url,body,String.class);
    }
    private Map getClientByEmail(String email){

        String url = companyServiceUrl + "/internal/client/by-email?email=" + email;

        return restTemplate.getForObject(url, Map.class);
    }
    private Long getBotId(Long clientId){

        String url = companyServiceUrl + "/internal/bot/by-client/" + clientId;

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", jwtTokenServices.getToken());

        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<Long> response =
                restTemplate.exchange(url, HttpMethod.GET, request, Long.class);

        return response.getBody();
    }
    private void loginToCompany(String email){

        String url = companyServiceUrl + "/api/v1/auth/login";

        Map<String,Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", "5678"); // 🔥 TEMP (same as DB)

        ResponseEntity<Map> response =
                restTemplate.postForEntity(url, body, Map.class);

        Map success = (Map) response.getBody().get("successResponse");
        Map data = (Map) success.get("data");

        String token = data.get("token").toString();

        jwtTokenServices.setToken("Bearer " + token);

        System.out.println("🔥 JWT SAVED = " + token);
    }
    private Long getBotIdByToken(){

        String url = companyServiceUrl + "/internal/bot/by-token?token=" + BOT_TOKEN;

        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", jwtTokenServices.getToken());

        HttpEntity<Void> request = new HttpEntity<>(headers);

        ResponseEntity<Long> response =
                restTemplate.exchange(url, HttpMethod.GET, request, Long.class);

        return response.getBody();
    }
    // ================= FILE UPLOAD METHOD =================

    private String saveFile(MultipartFile file) {

        try {
            String uploadDir = "uploads/chatbot/";

            File dir = new File(uploadDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }

            String fileName = System.currentTimeMillis() + "_" + file.getOriginalFilename();

            Path path = Paths.get(uploadDir + fileName);
            Files.write(path, file.getBytes());

            return "http://localhost:8080/" + uploadDir + fileName;

        } catch (Exception e) {
            throw new RuntimeException("File upload failed");
        }
    }
}