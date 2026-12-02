from __future__ import annotations

import asyncio
import logging
import smtplib
from email.message import EmailMessage

from app.core.config import is_relaxed_environment, settings

logger = logging.getLogger("postax.email")


class EmailService:
    @staticmethod
    async def send_activation_invitation(
        recipient_email: str | None,
        recipient_name: str,
        username: str,
        temporary_password: str,
        activation_token: str,
    ) -> None:
        """
        Send activation email containing temporary credentials and activation token.
        Can be dispatched via FastAPI BackgroundTasks or message queue.
        """
        activation_link = f"https://postax.vn/activate?token={activation_token}&user={username}"
        message = (
            f"\n[EMAIL NOTIFICATION TO: {recipient_email or username}]\n"
            f"Kính gửi {recipient_name},\n"
            f"Tài khoản của bạn tại hệ thống PosTax đã được khởi tạo.\n"
            f"- Tên đăng nhập: {username}\n"
            f"- Mật khẩu tạm thời: {temporary_password}\n"
            f"- Mã kích hoạt: {activation_token}\n"
            f"- Link kích hoạt: {activation_link}\n"
            f"Lưu ý: Mã có hiệu lực trong 24 giờ. Vui lòng đổi mật khẩu ngay tại lần đầu đăng nhập.\n"
        )
        logger.info(message)
        # Integrated with SMTP / SES / SendGrid in production

    @staticmethod
    async def send_mail(to: str, subject: str, body: str) -> None:
        """Gửi mail text qua SMTP (STARTTLS) ở thread riêng. SMTP_HOST trống: chỉ ghi log để dev/test đọc link."""
        if not settings.SMTP_HOST:
            # The body holds a login token: only development/test may write it to the log.
            if is_relaxed_environment(settings.ENVIRONMENT):
                logger.info("[EMAIL TO: %s] %s\n%s", to, subject, body)
            else:
                logger.warning("SMTP_HOST chưa cấu hình, không gửi được email '%s'", subject)
            return
        msg = EmailMessage()
        msg["From"], msg["To"], msg["Subject"] = settings.SMTP_FROM, to, subject
        msg.set_content(body)

        def _send() -> None:
            with smtplib.SMTP(settings.SMTP_HOST, settings.SMTP_PORT, timeout=15) as smtp:
                smtp.starttls()
                if settings.SMTP_USER:
                    smtp.login(settings.SMTP_USER, settings.SMTP_PASSWORD)
                smtp.send_message(msg)

        await asyncio.to_thread(_send)
