def ok():
	return 1

def spaces():
    x = 1
    if x:
        return x

def mixed():
	if True:
	    y = 2
		return y

def continuation():
	z = foo(1,
	        2)
	w = 1 + \
          2
	s = """doc
    keep these spaces
	"""
	return z

def comments():
	# fine
    # comment-only line: ignored
	return 0

def leftover():
	   x = 3
	return x
