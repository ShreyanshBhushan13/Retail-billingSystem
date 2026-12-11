package in.hisabkitab.billingsoftware.util;

import in.hisabkitab.billingsoftware.exception.BusinessException;

public final class IndianMobileNumber {
    private IndianMobileNumber() {}

    public static String requireValid(String value) {
        if (value == null || !value.matches("[6-9][0-9]{9}")) {
            throw new BusinessException("Enter a valid 10-digit Indian mobile number starting with 6, 7, 8, or 9");
        }
        return value;
    }
}
