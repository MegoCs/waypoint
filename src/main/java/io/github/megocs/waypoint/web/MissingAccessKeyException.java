package io.github.megocs.waypoint.web;

/** A learner's data was requested without saying which key opens it. */
class MissingAccessKeyException extends RuntimeException {

  MissingAccessKeyException() {
    super("Send the learner's access key in the header 'Authorization: Bearer <accessKey>'.");
  }
}
