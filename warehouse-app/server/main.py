"""Сервер учёта товаров на складе: FastAPI + SQLAlchemy (PostgreSQL / SQLite) + проверка Firebase-токена."""
import os
from datetime import datetime, timezone
from typing import List, Literal, Optional

from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import Column, DateTime, ForeignKey, Integer, String, create_engine
from sqlalchemy.orm import Session, declarative_base, sessionmaker

# ---------- База данных ----------
raw_db_url = os.getenv("DATABASE_URL", "sqlite:///./warehouse.db").strip()
if raw_db_url.startswith("postgres://"):
    DATABASE_URL = raw_db_url.replace("postgres://", "postgresql://", 1)
else:
    DATABASE_URL = raw_db_url

connect_args = {"check_same_thread": False} if DATABASE_URL.startswith("sqlite") else {}
engine = create_engine(DATABASE_URL, connect_args=connect_args, pool_pre_ping=True)
SessionLocal = sessionmaker(bind=engine, autoflush=False)
Base = declarative_base()


class Product(Base):
    __tablename__ = "products"
    id = Column(Integer, primary_key=True)
    name = Column(String, nullable=False)
    barcode = Column(String, unique=True, nullable=True)
    quantity = Column(Integer, nullable=False, default=0)


class Movement(Base):
    """Журнал движений: остаток меняется только через него."""
    __tablename__ = "movements"
    id = Column(Integer, primary_key=True)
    product_id = Column(Integer, ForeignKey("products.id"), nullable=False)
    type = Column(String, nullable=False)  # "in" / "out"
    quantity = Column(Integer, nullable=False)
    user_id = Column(String, nullable=True)
    created_at = Column(DateTime, default=lambda: datetime.now(timezone.utc))


Base.metadata.create_all(engine)


def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


# ---------- Авторизация через Firebase ----------
FIREBASE_CRED = os.getenv("FIREBASE_CRED")
if FIREBASE_CRED:
    import firebase_admin
    from firebase_admin import auth as fb_auth, credentials

    firebase_admin.initialize_app(credentials.Certificate(FIREBASE_CRED))


def current_user(authorization: Optional[str] = Header(None)) -> str:
    if not FIREBASE_CRED:
        return "dev-user"
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "Нет токена")
    try:
        return fb_auth.verify_id_token(authorization[7:])["uid"]
    except Exception:
        raise HTTPException(401, "Неверный токен")


# ---------- Схемы ----------
class ProductIn(BaseModel):
    name: str = Field(min_length=1)
    barcode: Optional[str] = None
    quantity: int = Field(default=0, ge=0)


class ProductOut(BaseModel):
    id: int
    name: str
    barcode: Optional[str]
    quantity: int
    model_config = {"from_attributes": True}


class MovementIn(BaseModel):
    type: Literal["in", "out"]
    quantity: int = Field(gt=0)


# ---------- API ----------
app = FastAPI(title="Warehouse API")


@app.get("/products", response_model=List[ProductOut])
def list_products(db: Session = Depends(get_db), user: str = Depends(current_user)):
    return db.query(Product).order_by(Product.name).all()


@app.post("/products", response_model=ProductOut, status_code=201)
def create_product(data: ProductIn, db: Session = Depends(get_db), user: str = Depends(current_user)):
    clean_barcode = data.barcode.strip() if data.barcode and data.barcode.strip() else None
    if clean_barcode and db.query(Product).filter_by(barcode=clean_barcode).first():
        raise HTTPException(409, "Товар с таким штрихкодом уже есть")
    product = Product(name=data.name.strip(), barcode=clean_barcode, quantity=data.quantity)
    db.add(product)
    db.flush()
    if data.quantity > 0:
        db.add(Movement(product_id=product.id, type="in", quantity=data.quantity, user_id=user))
    db.commit()
    db.refresh(product)
    return product


@app.post("/products/{product_id}/movements", response_model=ProductOut)
def add_movement(product_id: int, m: MovementIn, db: Session = Depends(get_db), user: str = Depends(current_user)):
    product = db.get(Product, product_id)
    if not product:
        raise HTTPException(404, "Товар не найден")
    if m.type == "out":
        if product.quantity < m.quantity:
            raise HTTPException(400, "Недостаточно товара на складе")
        product.quantity -= m.quantity
    else:
        product.quantity += m.quantity
    db.add(Movement(product_id=product.id, type=m.type, quantity=m.quantity, user_id=user))
    db.commit()
    db.refresh(product)
    return product


@app.delete("/products/{product_id}", status_code=204)
def delete_product(product_id: int, db: Session = Depends(get_db), user: str = Depends(current_user)):
    product = db.get(Product, product_id)
    if not product:
        raise HTTPException(404, "Товар не найден")
    db.query(Movement).filter_by(product_id=product_id).delete()
    db.delete(product)
    db.commit()
