package com.surnameservers.ssh.domain

import java.net.IDN

object ConnectionValidator {
    fun validate(name:String,address:String,username:String,port:String):HostValidationResult {
        val n=name.trim()
        if(n.isEmpty() || n.length>80 || n.any(Char::isISOControl))
            return HostValidationResult.Invalid(HostValidationResult.Field.NAME,"Use a connection name between 1 and 80 printable characters.")
        if(!isValidAddress(address.trim()))
            return HostValidationResult.Invalid(HostValidationResult.Field.ADDRESS,"Enter a valid DNS hostname, IPv4 address, or IPv6 literal.")
        val u=username.trim()
        if(u.isEmpty() || u.length>255 || u.any { it.isWhitespace() || it.isISOControl() })
            return HostValidationResult.Invalid(HostValidationResult.Field.USERNAME,"Enter a username without whitespace or control characters (1–255 characters).")
        val p=port.toIntOrNull()
        if(p==null || p !in 1..65535)
            return HostValidationResult.Invalid(HostValidationResult.Field.PORT,"Port must be a number from 1 to 65535.")
        return HostValidationResult.Valid
    }

    fun duplicateName(name: String): String {
        val suffix = " copy"
        val prefixLimit = 80 - suffix.length
        var prefix = name.take(prefixLimit)
        val endsWithHighSurrogate = prefix.lastOrNull()?.let { it in '\uD800'..'\uDBFF' } == true
        val nextIsLowSurrogate = name.getOrNull(prefixLimit)?.let { it in '\uDC00'..'\uDFFF' } == true
        if (endsWithHighSurrogate && nextIsLowSurrogate) {
            prefix = prefix.dropLast(1)
        }
        return prefix.trimEnd() + suffix
    }

    fun isValidAddress(value:String):Boolean {
        if(value.isBlank() || value.length>253 || value.any(Char::isWhitespace) || value.any(Char::isISOControl)) return false
        if(':' in value) return isValidIpv6(value)
        if(value.all { it.isDigit() || it=='.' }) return isValidIpv4(value)
        val hostname=runCatching { IDN.toASCII(value,IDN.USE_STD3_ASCII_RULES) }.getOrNull() ?: return false
        if(hostname.length>253 || hostname.endsWith('.')) return false
        if (hostname.all { it in '0'..'9' || it == '.' }) return isValidIpv4(hostname)
        return hostname.split('.').all { label ->
            label.isNotEmpty() && label.length<=63 && label.first().isLetterOrDigit() &&
                label.last().isLetterOrDigit() && label.all { it.isLetterOrDigit() || it=='-' }
        }
    }

    private fun isValidIpv6(value:String):Boolean {
        if('%' in value || value.count { it==':' }<2) return false
        if(value.startsWith(':') && !value.startsWith("::")) return false
        if(value.endsWith(':') && !value.endsWith("::")) return false
        if(value.indexOf("::")!=value.lastIndexOf("::")) return false
        val compressed="::" in value
        val parts=value.split(':').filter(String::isNotEmpty)
        val ipv4Tail=parts.lastOrNull()?.contains('.')==true
        if (ipv4Tail) {
            val suffix = parts.last()
            if (!value.endsWith(suffix) || !isValidIpv4(suffix)) return false
        }
        val hex=if(ipv4Tail) parts.dropLast(1) else parts
        if(hex.any { it.length>4 || it.any { c -> c !in '0'..'9' && c !in 'a'..'f' && c !in 'A'..'F' } }) return false
        val groups=hex.size+(if(ipv4Tail) 2 else 0)
        return if(compressed) groups<8 else groups==8
    }

    private fun isValidIpv4(value:String):Boolean {
        val octets=value.split('.')
        return octets.size==4 && octets.all {
            it.isNotEmpty() && it.all { digit -> digit in '0'..'9' } &&
                (it=="0" || !it.startsWith('0')) &&
                it.toIntOrNull()?.let { number -> number in 0..255 }==true
        }
    }
}

object GroupTreePolicy {
    fun canMove(groupId:String,newParentId:String?,groups:Collection<HostGroup>):Boolean {
        if(newParentId==null) return true
        if(groupId==newParentId) return false
        val byId=groups.associateBy(HostGroup::id)
        var cursor=byId[newParentId] ?: return false
        val visited=mutableSetOf<String>()
        while(true) {
            if(!visited.add(cursor.id) || cursor.id==groupId) return false
            val parent=cursor.parentGroupId ?: return true
            cursor=byId[parent] ?: return false
        }
    }
}
