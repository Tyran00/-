import json
import os
from typing import Optional

from fastapi import Depends, Header, HTTPException
from sqlalchemy.orm import Session

from models import User

FIREBASE_CRED = os.getenv("FIREBASE_CRED")
ADMIN_EMAILS = {
    e.strip().lower()
    for e in os.getenv("ADMIN_EMAILS", "").split(",")
    if e.strip()
}

if FIREBASE_CRED:
    import firebase_admin
    from firebase_admin import auth as fb_auth, credentials

    if not firebase_admin._apps:
        raw_cred = FIREBASE_CRED.strip()
        cert_input = json.loads(raw_cred) if raw_cred.startswith("{") else raw_cred
        firebase_admin.initialize_app(credentials.Certificate(cert_input))


def _verify_token(authorization: Optional[str]) -> dict:
    if not FIREBASE_CRED:
        return {"uid": "dev-user", "email": "dev@example.com"}

    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Нет токена")

    token = authorization[7:].strip()
    try:
        return fb_auth.verify_id_token(token)
    except Exception:
        raise HTTPException(status_code=401, detail="Неверный токен")


def get_current_user(
    authorization: Optional[str] = Header(None),
    db: Session = None,
) -> User:
    raise NotImplementedError


def build_current_user_dep(get_db_func):
    def current_user_dep(
        authorization: Optional[str] = Header(None),
        db: Session = Depends(get_db_func),
    ) -> User:
        claims = _verify_token(authorization)
        uid = claims.get("uid")
        email = claims.get("email")

        user = db.query(User).filter(User.firebase_uid == uid).first()
        if not user:
            default_role = "admin" if (email and email.lower() in ADMIN_EMAILS) else "client"
            user = User(
                firebase_uid=uid,
                email=email,
                full_name=email.split("@")[0] if email else "Пользователь",
                role=default_role,
            )
            db.add(user)
            db.commit()
            db.refresh(user)
        elif email and email.lower() in ADMIN_EMAILS and user.role != "admin":
            user.role = "admin"
            db.commit()
            db.refresh(user)

        return user

    return current_user_dep


def require_role(*allowed_roles: str):
    def role_checker(user: User) -> User:
        if user.role not in allowed_roles:
            raise HTTPException(status_code=403, detail="Недостаточно прав для этой роли")
        return user

    return role_checker
