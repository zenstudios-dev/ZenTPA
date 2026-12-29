package me.maybeizen.zentpa.domain;

/** Submissions must be non-blocking and preserve invocation order. */
public interface RequestJournal {
  void insertRequest(TpaRequest request);

  void deleteRequest(String requestId);
}
