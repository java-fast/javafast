package io.javafast.config

import io.javafast.test.TestUtils
import spock.lang.Specification
import spock.lang.Timeout

@Timeout(5)
class ServerConfigSpec extends Specification implements TestUtils {

    def 'server config default' () {
        given:
        create {
            it.routes.get('/', ctx -> ctx.result('Client ip: ' + ctx.ip()))
        }

        expect:
        verifyAll(get('/')) {
            statusCode() == 200
            body() == 'Client ip: 127.0.0.1'
        }
    }

    def 'server config trusted proxies' () {
        given:
        create {
            it.server.trustedProxies('127.0.0.1', '10.0.0.0')
            it.routes.get('/', ctx -> ctx.result('Client ip: ' + ctx.ip()))
        }

        expect:
        verifyAll(get('/', ['X-Forwarded-For': '10.0.0.0'])) {
            statusCode() == 200
            body() == 'Client ip: 10.0.0.0'
        }
    }

}
