package com.dontgetfooled.common

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

class NotFoundException(message: String) : RuntimeException(message)

class TooManyRequestsException(message: String) : RuntimeException(message)

/** JSON errors for the API only; website pages use Spring Boot's HTML error pages. */
@RestControllerAdvice(basePackages = ["com.dontgetfooled.post", "com.dontgetfooled.scamcheck", "com.dontgetfooled.admin"])
class ApiExceptionHandler {

    @ExceptionHandler(NotFoundException::class)
    fun notFound(e: NotFoundException) = problem(HttpStatus.NOT_FOUND, e.message)

    @ExceptionHandler(TooManyRequestsException::class)
    fun tooMany(e: TooManyRequestsException) = problem(HttpStatus.TOO_MANY_REQUESTS, e.message)

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun invalid(e: MethodArgumentNotValidException) = problem(
        HttpStatus.BAD_REQUEST,
        e.bindingResult.fieldErrors.joinToString("; ") { "${it.field}: ${it.defaultMessage}" },
    )

    @ExceptionHandler(HandlerMethodValidationException::class)
    fun invalidParams(e: HandlerMethodValidationException) = problem(
        HttpStatus.BAD_REQUEST,
        e.allErrors.joinToString("; ") { it.defaultMessage ?: "invalid value" },
    )

    @ExceptionHandler(HttpMessageNotReadableException::class, MethodArgumentTypeMismatchException::class)
    fun unreadable(e: Exception) = problem(HttpStatus.BAD_REQUEST, "Malformed request: check field names and values")

    private fun problem(status: HttpStatus, detail: String?) =
        ProblemDetail.forStatusAndDetail(status, detail ?: status.reasonPhrase)
}
