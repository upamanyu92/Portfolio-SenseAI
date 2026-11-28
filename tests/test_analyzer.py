import os
import unittest
from unittest.mock import AsyncMock, MagicMock, patch

from app.analyzer import get_portfolio_analysis, sanitize_data


class AnalyzerTests(unittest.IsolatedAsyncioTestCase):
    def test_sanitize_data_redacts_pan_and_ids(self) -> None:
        text = "Client ABCDE1234F called from 9876543210"
        sanitized = sanitize_data(text)

        self.assertIn("[PAN_REDACTED]", sanitized)
        self.assertIn("[ID_REDACTED]", sanitized)
        self.assertNotIn("ABCDE1234F", sanitized)
        self.assertNotIn("9876543210", sanitized)

    async def test_fallback_analysis_shape(self) -> None:
        result = await get_portfolio_analysis("HOLDINGS INFY TCS")

        self.assertIn("confidence_score", result)
        self.assertIn("logic_breakdown", result)
        self.assertIn("data_verifier", result)
        self.assertGreaterEqual(result["sentiment_score"], 0)
        self.assertLessEqual(result["sentiment_score"], 100)

    @patch.dict(
        os.environ,
        {
            "CLOUD_LLM_ENDPOINT": "https://example.com/llm",
            "CLOUD_LLM_API_KEY": "secret",
            "CLOUD_LLM_MODEL": "gemini-1.5-flash",
        },
        clear=False,
    )
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_cloud_analysis_path(self, mock_async_client: MagicMock) -> None:
        response = MagicMock()
        response.raise_for_status.return_value = None
        response.json.return_value = {
            "analysis": {
                "tickers": ["INFY"],
                "sentiment_score": 62,
                "confidence_score": 91,
                "logic_breakdown": "Mocked cloud response",
                "data_verifier": ["Headline A"],
                "suggested_move": "Hold",
            }
        }
        client = AsyncMock()
        client.post.return_value = response
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 100")
        self.assertEqual(result["provider"], "cloud")
        self.assertEqual(result["tickers"], ["INFY"])

        # The model is told it has no news or market data, so it can't claim to.
        payload = client.post.call_args.kwargs["json"]
        self.assertIn("no access to news, live prices or market data", str(payload))

    @patch.dict(os.environ, {"CLOUD_LLM_ENDPOINT": "", "CLOUD_LLM_API_KEY": "", "ANTHROPIC_API_KEY": ""}, clear=False)
    async def test_fallback_does_not_claim_news_or_market_data(self) -> None:
        result = await get_portfolio_analysis("HOLDINGS INFY TCS")

        self.assertEqual(result["provider"], "fallback")
        self.assertIn("No AI model, news or market data was used", result["logic_breakdown"])
        self.assertTrue(all("live market data" not in flag for flag in result["risk_flags"]))


NVIDIA_ENV = {
    "CLOUD_LLM_ENDPOINT": "https://integrate.api.nvidia.com/v1",
    "CLOUD_LLM_API_KEY": "test-key",
    "CLOUD_LLM_MODEL": "nvidia/nemotron-3.5-lightning-30b-a3b",
    "ANTHROPIC_API_KEY": "",
    "CLOUD_LLM_ENABLE_THINKING": "",
}


def _openai_response(content: str) -> MagicMock:
    response = MagicMock()
    response.raise_for_status.return_value = None
    response.json.return_value = {
        "choices": [
            {
                "message": {
                    "role": "assistant",
                    "content": content,
                    "reasoning_content": "Thinking about {braces} that are not the answer",
                }
            }
        ]
    }
    return response


ANALYSIS_JSON = (
    '{"tickers": ["INFY"], "sentiment_score": 58, "confidence_score": 74, '
    '"logic_breakdown": "IT-heavy", "data_verifier": ["1 holding"], "suggested_move": "Diversify", '
    '"risk_flags": ["Concentration"], "top_actions": [{"ticker": "INFY", "action": "HOLD", '
    '"reason": "Core position", "priority": "medium"}]}'
)


class OpenAICompatibleTests(unittest.IsolatedAsyncioTestCase):
    @patch.dict(os.environ, NVIDIA_ENV, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_openai_compatible_chat_path(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response(f"```json\n{ANALYSIS_JSON}\n```")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["provider"], "cloud")
        self.assertEqual(result["sentiment_score"], 58)
        self.assertEqual(result["top_actions"][0]["action"], "HOLD")
        url = client.post.call_args.args[0]
        payload = client.post.call_args.kwargs["json"]
        headers = client.post.call_args.kwargs["headers"]
        self.assertEqual(url, "https://integrate.api.nvidia.com/v1/chat/completions")
        self.assertEqual(payload["model"], "nvidia/nemotron-3.5-lightning-30b-a3b")
        self.assertEqual(payload["messages"][-1]["role"], "user")
        self.assertNotIn("input", payload)
        self.assertNotIn("chat_template_kwargs", payload)  # only sent when configured
        self.assertEqual(headers["Authorization"], "Bearer test-key")

    @patch.dict(os.environ, {**NVIDIA_ENV, "CLOUD_LLM_ENABLE_THINKING": "true", "CLOUD_LLM_REASONING_BUDGET": "2048"}, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_thinking_toggle_and_think_blocks(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response(f"<think>weigh {{risk}} first</think>{ANALYSIS_JSON}")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("INFY 25")

        self.assertEqual(result["sentiment_score"], 58)
        payload = client.post.call_args.kwargs["json"]
        self.assertEqual(payload["chat_template_kwargs"], {"enable_thinking": True})
        self.assertEqual(payload["reasoning_budget"], 2048)
        self.assertEqual(payload["max_tokens"], 1500 + 2048)

    @patch.dict(os.environ, {**NVIDIA_ENV, "CLOUD_LLM_ENABLE_THINKING": "false"}, clear=False)
    @patch("app.analyzer.httpx.AsyncClient")
    async def test_thinking_disabled_and_malformed_reply_falls_back(self, mock_async_client: MagicMock) -> None:
        client = AsyncMock()
        client.post.return_value = _openai_response("Sorry, I can't help with that.")
        mock_async_client.return_value.__aenter__.return_value = client

        result = await get_portfolio_analysis("HOLDINGS INFY")

        self.assertEqual(result["provider"], "fallback")
        payload = client.post.call_args.kwargs["json"]
        self.assertEqual(payload["chat_template_kwargs"], {"enable_thinking": False})
        self.assertNotIn("reasoning_budget", payload)


if __name__ == "__main__":
    unittest.main()
