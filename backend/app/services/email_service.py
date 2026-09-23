from __future__ import annotations

import logging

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
