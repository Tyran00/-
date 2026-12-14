"""Сервер учёта товаров на складе: FastAPI + SQLAlchemy + проверка Firebase-токена и ролей."""
import os
from typing import List, Literal, Optional

from fastapi import Depends, FastAPI, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy import create_engine
from sqlalchemy.orm import Session, sessionmaker

from auth import build_current_user_dep, require_role
from models import Base, Movement, Product, User

# ---------- База данных ----------
raw_db_url = os.getenv("DATABASE_URL", "sqlite:///./warehouse.db").strip()
if raw_db_url.startswith("postgres://"):
    DATABASE_URL = raw_db_url.replace("postgres://", "postgresql://", 1)
else:
    DATABASE_URL = raw_db_url

connect_args = {"check_same_thread": False} if DATABASE_URL.startswith("sqlite") else {}
engine = create_engine(DATABASE_URL, connect_args=connect_args, pool_pre_ping=True)
SessionLocal = sessionmaker(bind=engine, autoflush=False)

Base.metadata.create_all(engine)


def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


current_user = build_current_user_dep(get_db)


def staff_only(user: User = Depends(current_user)) -> User:
    return require_role("admin", "packer")(user)


# ---------- Схемы ----------
class MeOut(BaseModel):
    id: int
    email: Optional[str] = None
    full_name: Optional[str] = None
    role: str
    model_config = {"from_attributes": True}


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


@app.get("/auth/me", response_model=MeOut)
def get_me(user: User = Depends(current_user)):
    return user


@app.get("/products", response_model=List[ProductOut])
def list_products(db: Session = Depends(get_db), user: User = Depends(current_user)):
    return db.query(Product).order_by(Product.name).all()


@app.post("/products", response_model=ProductOut, status_code=201)
def create_product(
    data: ProductIn,
    db: Session = Depends(get_db),
    user: User = Depends(staff_only),
):
    clean_barcode = data.barcode.strip() if data.barcode and data.barcode.strip() else None
    if clean_barcode and db.query(Product).filter_by(barcode=clean_barcode).first():
        raise HTTPException(409, "Товар с таким штрихкодом уже есть")
    product = Product(name=data.name.strip(), barcode=clean_barcode, quantity=data.quantity)
    db.add(product)
    db.flush()
    if data.quantity > 0:
        db.add(Movement(product_id=product.id, type="in", quantity=data.quantity, user_id=user.firebase_uid))
    db.commit()
    db.refresh(product)
    return product


@app.post("/products/{product_id}/movements", response_model=ProductOut)
def add_movement(
    product_id: int,
    m: MovementIn,
    db: Session = Depends(get_db),
    user: User = Depends(staff_only),
):
    product = db.get(Product, product_id)
    if not product:
        raise HTTPException(404, "Товар не найден")
    if m.type == "out":
        if product.quantity < m.quantity:
            raise HTTPException(400, "Недостаточно товара на складе")
        product.quantity -= m.quantity
    else:
        product.quantity += m.quantity
    db.add(Movement(product_id=product.id, type=m.type, quantity=m.quantity, user_id=user.firebase_uid))
    db.commit()
    db.refresh(product)
    return product


@app.delete("/products/{product_id}", status_code=204)
def delete_product(
    product_id: int,
    db: Session = Depends(get_db),
    user: User = Depends(staff_only),
):
    product = db.get(Product, product_id)
    if not product:
        raise HTTPException(404, "Товар не найден")
    db.query(Movement).filter_by(product_id=product_id).delete()
    db.delete(product)
    db.commit()
