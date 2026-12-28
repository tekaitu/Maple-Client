import { configure } from "@testing-library/dom";

// Pages are loaded with React.lazy, so the first visit in a test also transforms and imports that page. On a busy CI machine
// this takes longer than Testing Library's default of one second. Successful lookups still return as soon as they match.
configure({ asyncUtilTimeout: 10_000 });
