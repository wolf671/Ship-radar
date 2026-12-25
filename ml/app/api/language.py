from typing import Annotated

from fastapi import APIRouter, Depends, Request

from app.llm import ask, explain, news
from app.llm.client import LlmClient
from app.models.language import (
    AskSqlRequest,
    AskSqlResult,
    ExplainRequest,
    Explanation,
    NewsRequest,
    NewsResponse,
)

router = APIRouter(tags=["language"])
PATHS = ("/v1/explain", "/v1/news/tag", "/v1/ask/sql")


def llm_client(request: Request) -> LlmClient:
    return request.app.state.llm


Llm = Annotated[LlmClient, Depends(llm_client)]


@router.post(PATHS[0])
async def explain_score(request: ExplainRequest, llm: Llm) -> Explanation:
    return await explain.explain(request, llm)


@router.post(PATHS[1])
async def tag_news(request: NewsRequest, llm: Llm) -> NewsResponse:
    return await news.tag(request.items, llm)


@router.post(PATHS[2])
async def ask_sql(request: AskSqlRequest, llm: Llm) -> AskSqlResult:
    return await ask.to_sql(request, llm)
