import "./OtpRequestStatus.css";

const OtpRequestStatus = ({ cooldownSeconds = 0, cooldownText, className = "" }) => {
  if (cooldownSeconds <= 0) return null;

  return <div className={`otp-request-status ${className}`} role="status" aria-live="polite">
    {cooldownText}
  </div>
};

export default OtpRequestStatus;
