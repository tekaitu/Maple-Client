import { beforeEach } from "vitest";
import { libraryCache } from "../../src/core/library";
import { configure } from "@testing-library/dom";

// Pages are loaded with React.lazy, so the first visit in a test also transforms and imports that page. On a busy CI machine
// this takes longer than Testing Library's default of one second. Successful lookups still return as soon as they match.
configure({ asyncUtilTimeout: 10_000 });

// Search answers are kept between visits, which must not leak from one test into the next.
beforeEach(() => {
  libraryCache.clear();
  if (typeof window !== "undefined") window.sessionStorage.clear();
});
