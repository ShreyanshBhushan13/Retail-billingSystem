package in.smitapriya.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CustomerResponse {
    private String customerId;
    private String name;
    private String phoneNumber;
    private String email;
    private Integer loyaltyPoints;
    private Double totalSpent;
    private Integer visitCount;
}
