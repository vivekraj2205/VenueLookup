import unittest
from unittest.mock import patch
import precompute_search_embeddings as cache

class EmbeddingCacheTest(unittest.TestCase):
    def test_valid_vector_and_version_bound_text(self):
        v = bytes([127]) + bytes(383)
        row = {"model":cache.MODEL_KEY, "text":"Public hall", "sha":cache.digest("Public hall"), "vector":v.hex()}
        self.assertTrue(cache.is_current(row))
        self.assertFalse(cache.is_current(dict(row,text="Changed hall")))
        self.assertFalse(cache.is_current(dict(row,model="other")))
        self.assertFalse(cache.is_current(dict(row,vector=bytes(384).hex())))
        self.assertFalse(cache.valid_vector(bytes([128,127])+bytes(382)))

    @patch.object(cache, "psql", return_value="1\n")
    def test_publish_requires_current_approved_identity_and_locked_exact_text(self, sql):
        row = {"id":"00000000-0000-4000-8000-000000000001","text":"Public hall\n\\.\nquoted"}
        v = bytes([127]) + bytes(383)
        self.assertEqual(cache.publish([(row,v)]),1)
        statement = sql.call_args.args[0]
        self.assertIn("status='APPROVED'",statement)
        self.assertIn("FOR UPDATE OF v",statement)
        self.assertIn("convert_to",statement)
        self.assertIn(row["text"].encode().hex(),statement)
        self.assertNotIn(row["text"],statement)
        self.assertIn(cache.digest(row["text"]),statement)
        with self.assertRaises(ValueError):cache.publish([(row,bytes(384))])
        with self.assertRaises(ValueError):cache.publish([({"id":"invalid","text":"public"},v)])

if __name__ == "__main__":
    unittest.main()
