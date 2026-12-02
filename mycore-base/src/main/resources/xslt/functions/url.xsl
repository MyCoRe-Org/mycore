<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="3.0"
  xmlns:mcrurl="http://www.mycore.de/xslt/url"
  xmlns:xs="http://www.w3.org/2001/XMLSchema"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  exclude-result-prefixes="#all">

  <xsl:function name="mcrurl:get-param" as="xs:string">
    <xsl:param name="url" as="xs:string" />
    <xsl:param name="par" as="xs:string" />

    <xsl:variable name="afterParam">
      <xsl:choose>
        <xsl:when test="contains($url,concat('?',$par,'='))">
          <!-- Parameter is right after a question mark //-->
          <xsl:value-of select="substring-after($url,concat('?',$par,'='))" />
        </xsl:when>
        <xsl:when test="contains($url,concat('&amp;',$par,'='))">
                    <!-- Parameter is right after a & sign //-->
          <xsl:value-of select="substring-after($url,concat('&amp;',$par,'='))" />
        </xsl:when>
        <xsl:otherwise>
                    <!-- The parameter is not specified //-->
        </xsl:otherwise>
      </xsl:choose>
    </xsl:variable>
    <xsl:choose>
      <xsl:when test="contains($afterParam,'&amp;')">
        <!-- cut off other parameters -->
        <xsl:value-of select="substring-before($afterParam,'&amp;')" />
      </xsl:when>
      <xsl:otherwise>
        <xsl:value-of select="$afterParam" />
      </xsl:otherwise>
    </xsl:choose>
  </xsl:function>

  <xsl:function name="mcrurl:add-session" as="xs:string">
    <xsl:param name="url" />
    <!-- There are two possibility for a parameter to appear in an URL:
         1.) after a ? sign
         2.) after a & sign
         In both cases the value is either limited by a & sign or the string end
         //-->
    <xsl:choose>
      <xsl:when test="starts-with($url,$WebApplicationBaseURL)">
        <!--The document is on our server-->
        <xsl:variable name="pathPart">
          <xsl:choose>
            <xsl:when test="contains($url,'?')">
              <xsl:value-of select="substring-before($url,'?')" />
            </xsl:when>
            <xsl:otherwise>
              <xsl:value-of select="$url" />
            </xsl:otherwise>
          </xsl:choose>
        </xsl:variable>
        <xsl:variable name="queryPart">
          <xsl:value-of select="substring-after($url,$pathPart)" />
        </xsl:variable>
        <xsl:value-of select="concat($pathPart,$queryPart)" />
      </xsl:when>
      <xsl:otherwise>
        <xsl:value-of select="$url" />
      </xsl:otherwise>
    </xsl:choose>
  </xsl:function>

  <xsl:function name="mcrurl:delete-session" as="xs:string">
    <xsl:param name="url" />
    <xsl:value-of select="replace($url, ';jsessionid=[^?#]+', '')" />
  </xsl:function>

  <xsl:function name="mcrurl:set-param">
    <xsl:param name="url" />
    <xsl:param name="par" />
    <xsl:param name="value" />
    <!-- There are two possibility for a parameter to appear in an URL:
         1.) after a ? sign
         2.) after a & sign
         In both cases the value is either limited by a & sign or the string end
         //-->
    <xsl:variable name="asFirstParam">
      <xsl:value-of select="concat('?',$par,'=')" />
    </xsl:variable>
    <xsl:variable name="asOtherParam">
      <xsl:value-of select="concat('&amp;',$par,'=')" />
    </xsl:variable>
    <xsl:choose>
      <xsl:when test="contains($url,$asFirstParam) or contains($url,$asOtherParam)">
        <!-- Parameter is present -->
        <xsl:variable name="asParam">
          <xsl:choose>
            <xsl:when test="contains($url,$asFirstParam)">
              <!-- Parameter is right after a question mark //-->
              <xsl:value-of select="$asFirstParam" />
            </xsl:when>
            <xsl:when test="contains($url,$asOtherParam)">
              <!-- Parameter is right after a & sign //-->
              <xsl:value-of select="$asOtherParam" />
            </xsl:when>
          </xsl:choose>
        </xsl:variable>
        <xsl:variable name="newurl">
          <xsl:value-of select="substring-before($url,$asParam)" />
          <xsl:value-of select="$asParam" />
          <xsl:value-of select="$value" />
          <xsl:if test="contains(substring-after($url,$asParam),'&amp;')">
            <!--OK now we know that there are parameters left //-->
            <xsl:value-of select="concat('&amp;',substring-after(substring-after($url,$asParam),'&amp;'))" />
          </xsl:if>
          <xsl:if test="contains($url, '#')">
            <xsl:value-of select="concat('#',substring-after($url, '#'))" />
          </xsl:if>
        </xsl:variable>
        <xsl:value-of select="$newurl" />
      </xsl:when>
      <xsl:otherwise>
        <!-- The parameter is not yet specified //-->
        <xsl:choose>
          <xsl:when test="contains($url,'?')">
                        <!-- Other parameters are present //-->
            <xsl:value-of select="concat($url,'&amp;',$par,'=',$value)" />
          </xsl:when>
          <xsl:otherwise>
            <!-- No other parameter are present //-->
            <xsl:value-of select="concat($url,'?',$par,'=',$value)" />
          </xsl:otherwise>
        </xsl:choose>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:function>

  <xsl:function name="mcrurl:del-param" as="xs:string">
    <xsl:param name="url" as="xs:string?" />
    <xsl:param name="par" as="xs:string" />
  
    <!-- cleanup url, normalize empty sequence to string -->
    <xsl:variable name="u" as="xs:string" select="string($url)" />

    <!-- detect fragment (#...) -->
    <xsl:variable name="fragment" as="xs:string"
      select="if (contains($u, '#')) then concat('#', substring-after($u, '#')) else ''" />
    <xsl:variable name="url-no-frag" as="xs:string"
      select="if (contains($u, '#')) then substring-before($u, '#') else $u" />

    <!-- separate base url and query -->
    <xsl:variable name="base" as="xs:string"
      select="if (contains($url-no-frag, '?')) then substring-before($url-no-frag, '?') else $url-no-frag" />
    <xsl:variable name="query" as="xs:string"
      select="if (contains($url-no-frag, '?')) then substring-after($url-no-frag, '?') else ''" />

    <!-- keep all parameters with name ≠ $par (also supports empty params)-->
    <xsl:variable name="kept" as="xs:string*"
      select="tokenize($query, '&amp;')
                [. != '']
                [substring-before(concat(., '='), '=') != $par]" />

    <!-- build new url -->
    <xsl:sequence select="concat(
        if (exists($kept)) then concat($base, '?', string-join($kept, '&amp;')) else $base,
        $fragment )" />
  </xsl:function>

  <xsl:function name="mcrurl:url-encode" as="xs:string">
    <xsl:param name="value" as="xs:string?" />
    <xsl:sequence select="replace(replace(replace(encode-for-uri($value), '%20', '+'), '%2A', '*'), '~', '%7E')" />
  </xsl:function>

  <!--
    Encodes a path so that it can be used in a URI. Every path segment is encoded with encode-for-uri(),
    '/' is kept. Non-ASCII characters are always encoded as UTF-8 octets.
    Counterpart of org.mycore.common.xml.MCRXMLFunctions#encodeURIPath(String, boolean) with asciiOnly=true.
  -->
  <xsl:function name="mcrurl:encode-uri-path" as="xs:string">
    <xsl:param name="path" as="xs:string?" />
    <xsl:sequence select="string-join(tokenize(string($path), '/') ! encode-for-uri(.), '/')" />
  </xsl:function>

  <!--
    Decodes a path that was encoded with mcrurl:encode-uri-path(). Percent-encoded octets are decoded as UTF-8,
    malformed sequences are replaced by U+FFFD.
    Counterpart of org.mycore.common.xml.MCRXMLFunctions#decodeURIPath(String).
  -->
  <xsl:function name="mcrurl:decode-uri-path" as="xs:string">
    <xsl:param name="path" as="xs:string?" />
    <xsl:variable name="parts" as="xs:string*">
      <xsl:analyze-string select="string($path)" regex="(%[0-9A-Fa-f]{{2}})+">
        <xsl:matching-substring>
          <xsl:sequence select="codepoints-to-string(mcrurl:utf8-to-codepoints(
              for $hex in tokenize(substring(., 2), '%') return mcrurl:hex-to-integer($hex)))" />
        </xsl:matching-substring>
        <xsl:non-matching-substring>
          <xsl:sequence select="." />
        </xsl:non-matching-substring>
      </xsl:analyze-string>
    </xsl:variable>
    <xsl:sequence select="string-join($parts)" />
  </xsl:function>

  <xsl:function name="mcrurl:hex-to-integer" as="xs:integer" visibility="private">
    <xsl:param name="hex" as="xs:string" />
    <xsl:sequence select="fold-left(string-to-codepoints(upper-case($hex)), 0,
        function($value, $digit) { $value * 16 + (if ($digit le 57) then $digit - 48 else $digit - 55) })" />
  </xsl:function>

  <xsl:function name="mcrurl:utf8-to-codepoints" as="xs:integer*" visibility="private">
    <xsl:param name="octets" as="xs:integer*" />
    <xsl:if test="exists($octets)">
      <xsl:variable name="first" as="xs:integer" select="$octets[1]" />
      <xsl:variable name="length" as="xs:integer" select="
          if ($first lt 128) then 1
          else if ($first ge 194 and $first lt 224) then 2
          else if ($first ge 224 and $first lt 240) then 3
          else if ($first ge 240 and $first lt 245) then 4
          else 0" />
      <xsl:variable name="continuation" as="xs:integer*" select="subsequence($octets, 2, $length - 1)" />
      <xsl:choose>
        <xsl:when test="$length = 0 or count($continuation) ne $length - 1
            or (some $octet in $continuation satisfies ($octet lt 128 or $octet ge 192))">
          <xsl:sequence select="65533, mcrurl:utf8-to-codepoints(subsequence($octets, 2))" />
        </xsl:when>
        <xsl:otherwise>
          <xsl:variable name="lead" as="xs:integer"
            select="if ($length = 1) then $first else $first mod (if ($length = 2) then 32 else if ($length = 3) then 16 else 8)" />
          <xsl:variable name="codepoint" as="xs:integer"
            select="fold-left($continuation, $lead, function($value, $octet) { $value * 64 + $octet mod 64 })" />
          <!-- reject overlong encodings, surrogates and values beyond U+10FFFF -->
          <xsl:variable name="valid" as="xs:boolean" select="not(
              ($length = 3 and ($codepoint lt 2048 or ($codepoint ge 55296 and $codepoint lt 57344)))
              or ($length = 4 and ($codepoint lt 65536 or $codepoint gt 1114111)))" />
          <xsl:sequence select="(if ($valid) then $codepoint else 65533),
              mcrurl:utf8-to-codepoints(subsequence($octets, $length + 1))" />
        </xsl:otherwise>
      </xsl:choose>
    </xsl:if>
  </xsl:function>

</xsl:stylesheet>
