"""Requests and responses of the language endpoints. They match contracts/ml-api.yaml."""

from typing import Annotated, Literal, Self

from pydantic import BaseModel, Field, model_validator

from app.models.scoring import ScoreResult

LanguageProvider = Literal["anthropic", "template"]
Location = Literal[
    "AEJEA", "FIHEL", "FIHMN", "FIKTK", "FIRAU", "FITKU", "INMAA", "INMUN", "INNSA", "LKCMB",
    "OMSLL", "SGSIN", "hormuz", "bab_el_mandeb", "malacca", "suez", "gibraltar", "danish_straits",
]  # fmt: skip
Category = Literal["SECURITY", "WEATHER", "LABOUR", "CONGESTION", "ACCIDENT", "OTHER"]
AisText = Annotated[str | None, Field(max_length=100)]


class ExplainRequest(BaseModel):
    name: AisText
    destination: AisText
    score: ScoreResult


class Explanation(BaseModel):
    mmsi: int
    explanation: str
    provider: LanguageProvider


class NewsItem(BaseModel):
    id: str = Field(min_length=1, max_length=64)
    title: str = Field(min_length=1, max_length=500)
    domain: str | None = Field(max_length=300)


class NewsRequest(BaseModel):
    items: list[NewsItem] = Field(min_length=1, max_length=10)

    @model_validator(mode="after")
    def ids_differ(self) -> Self:
        if len({item.id for item in self.items}) != len(self.items):
            raise ValueError("ids must differ")
        return self


class NewsTags(BaseModel):
    id: str
    relevant: bool
    locations: list[Location]
    category: Category
    severity: float = Field(ge=0, le=1, allow_inf_nan=False)


class NewsResponse(BaseModel):
    results: list[NewsTags]
    provider: LanguageProvider


class AskSqlRequest(BaseModel):
    question: str = Field(min_length=1, max_length=500)
    views: str = Field(min_length=1, max_length=20_000)
    functions: list[Annotated[str, Field(max_length=50)]] = Field(max_length=100)


class AskSqlResult(BaseModel):
    sql: str | None
    explanation: str
    provider: LanguageProvider
