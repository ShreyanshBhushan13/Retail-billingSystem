package in.smitapriya.billingsoftware.io;

import lombok.Data;

@Data
public class VoiceCartRequest {
    private String transcript;
    private String language;
}
