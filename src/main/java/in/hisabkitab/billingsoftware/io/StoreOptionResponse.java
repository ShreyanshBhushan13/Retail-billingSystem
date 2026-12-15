package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class StoreOptionResponse {
    private String storeCode;
    private String shopName;
}
